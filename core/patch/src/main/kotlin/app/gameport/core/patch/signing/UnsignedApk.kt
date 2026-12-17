package app.gameport.core.patch.signing

import com.android.apksig.apk.ApkUtils
import com.android.apksig.util.DataSources
import java.io.RandomAccessFile

/** The largest offset a zip without zip64, which is what an APK is, can hold. */
internal const val MAX_ZIP_OFFSET = 0xFFFF_FFFFL

/** Where the end record of a zip says at which offset the central directory starts. */
internal const val EOCD_DIRECTORY_OFFSET_FIELD = 16

/** The sections of this file, after checking that it is what can be signed in place: a plain zip, with nothing after its end and no signature yet. Writes nothing. */
internal fun RandomAccessFile.unsignedApkSections(): ApkUtils.ZipSections {
    val source = DataSources.asDataSource(this)
    val sections = ApkUtils.findZipSections(source)
    check(sections.zipEndOfCentralDirectoryOffset + sections.zipEndOfCentralDirectory.remaining() == length()) { "bytes after the end of the zip" }
    check(length() < MAX_ZIP_OFFSET) { "zip64 is not an APK" }
    // An old block would stay in the file and be counted in the digest.
    check(runCatching { ApkUtils.findApkSigningBlock(source, sections) }.isFailure) { "already signed" }
    return sections
}
