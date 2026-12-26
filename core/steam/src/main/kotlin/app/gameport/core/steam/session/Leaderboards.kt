package app.gameport.core.steam.session

import android.util.Log
import com.google.protobuf.ByteString
import `in`.dragonbra.javasteam.base.ClientMsgProtobuf
import `in`.dragonbra.javasteam.base.IPacketMsg
import `in`.dragonbra.javasteam.enums.EMsg
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserverLbs.CMsgClientLBSFindOrCreateLB
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserverLbs.CMsgClientLBSFindOrCreateLBResponse
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserverLbs.CMsgClientLBSGetLBEntries
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserverLbs.CMsgClientLBSGetLBEntriesResponse
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserverLbs.CMsgClientLBSSetScore
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserverLbs.CMsgClientLBSSetScoreResponse
import `in`.dragonbra.javasteam.steam.handlers.ClientMsgHandler
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "GPBoards"
private const val ANSWER_TIMEOUT_MS = 8_000L

/** What a game asks for when it reads a board, by the numbers Steam gives to these. */
const val BOARD_REQUEST_USERS = 3

/** A leaderboard as Steam describes it. */
data class SteamBoard(val id: Int, val entries: Int, val sort: Int, val display: Int)

/** What sending a score changed. */
data class ScoreAnswer(val entries: Int, val changed: Boolean, val rankBefore: Int, val rank: Int)

/** A row of a board. [details] is what the game keeps with the score, in its own terms. */
data class BoardRow(val steamId: Long, val rank: Int, val score: Int, val details: List<Int>, val ugc: Long)

data class BoardRows(val entries: Int, val rows: List<BoardRow>)

/** What Steam says to a question about a board. */
sealed interface BoardAnswer<out T> {
    data class Given<T>(val value: T) : BoardAnswer<T>

    /** Steam answered and refused. */
    data class Refused(val result: EResult) : BoardAnswer<Nothing>

    /** No answer in time. */
    data object Silent : BoardAnswer<Nothing>
}

/** The details of a score travel as 32-bit numbers one after the other, lowest byte first. */
internal fun packDetails(details: List<Int>): ByteArray =
    ByteBuffer.allocate(details.size * 4).order(ByteOrder.LITTLE_ENDIAN).also { buffer -> details.forEach(buffer::putInt) }.array()

internal fun unpackDetails(bytes: ByteArray): List<Int> =
    ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).let { buffer -> List(bytes.size / 4) { buffer.getInt() } }

/** Receives Steam's answers about leaderboards, matched to the question by its job id. */
internal class BoardResponses : ClientMsgHandler() {
    private val waiting = ConcurrentHashMap<Long, CompletableDeferred<IPacketMsg>>()

    fun expect(job: Long): CompletableDeferred<IPacketMsg> = CompletableDeferred<IPacketMsg>().also { waiting[job] = it }

    fun forget(job: Long) {
        waiting.remove(job)
    }

    override fun handleMsg(packetMsg: IPacketMsg) {
        when (packetMsg.msgType) {
            EMsg.ClientLBSFindOrCreateLBResponse, EMsg.ClientLBSGetLBEntriesResponse, EMsg.ClientLBSSetScoreResponse -> waiting.remove(packetMsg.targetJobID)?.complete(packetMsg)
            else -> Unit
        }
    }
}

/** Sends [message] for [appId] and waits for its answer. The app is named in the header too: without it Steam does not answer. */
private suspend fun SteamSession.askBoards(appId: Int, message: ClientMsgProtobuf<*>): IPacketMsg? {
    val job = client.getNextJobID()
    message.sourceJobID = job
    message.protoHeader.setRoutingAppid(appId)
    val answer = boardResponses.expect(job.value)
    return try {
        client.send(message)
        withTimeoutOrNull(ANSWER_TIMEOUT_MS) { answer.await() }.also { if (it == null) Log.w(TAG, "app $appId: Steam did not answer ${message.msgType}") }
    } finally {
        boardResponses.forget(job.value)
    }
}

private fun <T> answered(result: Int, value: () -> T): BoardAnswer<T> {
    val outcome = EResult.from(result) ?: EResult.Fail
    return if (outcome == EResult.OK) BoardAnswer.Given(value()) else BoardAnswer.Refused(outcome)
}

/** The board of [appId] called [name]. With [make] it is made when it does not exist, sorted and shown as [sort] and [display] say. */
internal suspend fun SteamSession.findBoard(appId: Int, name: String, make: Boolean, sort: Int, display: Int): BoardAnswer<SteamBoard> {
    val message = ClientMsgProtobuf<CMsgClientLBSFindOrCreateLB.Builder>(CMsgClientLBSFindOrCreateLB::class.java, EMsg.ClientLBSFindOrCreateLB)
    message.body.setAppId(appId).setLeaderboardName(name).setCreateIfNotFound(make)
    if (make) message.body.setLeaderboardSortMethod(sort).setLeaderboardDisplayType(display)
    val packet = askBoards(appId, message) ?: return BoardAnswer.Silent
    val answer = ClientMsgProtobuf<CMsgClientLBSFindOrCreateLBResponse.Builder>(CMsgClientLBSFindOrCreateLBResponse::class.java, packet).body
    return answered(answer.eresult) { SteamBoard(answer.leaderboardId, answer.leaderboardEntryCount, answer.leaderboardSortMethod, answer.leaderboardDisplayType) }
}

/** Sends a score of the signed-in account. [method] is the game's: 1 keeps the best of the two, 2 replaces the one that is there. */
internal suspend fun SteamSession.setScore(appId: Int, board: Int, method: Int, score: Int, details: List<Int>): BoardAnswer<ScoreAnswer> {
    val message = ClientMsgProtobuf<CMsgClientLBSSetScore.Builder>(CMsgClientLBSSetScore::class.java, EMsg.ClientLBSSetScore)
    message.body.setAppId(appId).setLeaderboardId(board).setScore(score).setUploadScoreMethod(method).setDetails(ByteString.copyFrom(packDetails(details)))
    val packet = askBoards(appId, message) ?: return BoardAnswer.Silent
    val answer = ClientMsgProtobuf<CMsgClientLBSSetScoreResponse.Builder>(CMsgClientLBSSetScoreResponse::class.java, packet).body
    return answered(answer.eresult) { ScoreAnswer(answer.leaderboardEntryCount, answer.scoreChanged, answer.globalRankPrevious, answer.globalRankNew) }
}

/** Rows of a board: from [from] to [to] as [request] counts them, or the ones of [users] when it is [BOARD_REQUEST_USERS]. */
internal suspend fun SteamSession.readBoard(appId: Int, board: Int, request: Int, from: Int, to: Int, users: List<Long>): BoardAnswer<BoardRows> {
    val message = ClientMsgProtobuf<CMsgClientLBSGetLBEntries.Builder>(CMsgClientLBSGetLBEntries::class.java, EMsg.ClientLBSGetLBEntries)
    message.body.setAppId(appId).setLeaderboardId(board).setLeaderboardDataRequest(request)
    if (request == BOARD_REQUEST_USERS) users.forEach { message.body.addSteamids(it) } else message.body.setRangeStart(from).setRangeEnd(to)
    val packet = askBoards(appId, message) ?: return BoardAnswer.Silent
    val answer = ClientMsgProtobuf<CMsgClientLBSGetLBEntriesResponse.Builder>(CMsgClientLBSGetLBEntriesResponse::class.java, packet).body
    return answered(answer.eresult) {
        BoardRows(answer.leaderboardEntryCount, answer.entriesList.map { BoardRow(it.steamIdUser, it.globalRank, it.score, unpackDetails(it.details.toByteArray()), it.ugcId) })
    }
}
