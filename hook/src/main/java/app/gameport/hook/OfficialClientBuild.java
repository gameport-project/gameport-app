package app.gameport.hook;

/**
 * The build of Valve's own Steam client for Android that a game can run (see SteamHost). One exact file: the stand-in for Steam calls it by the places its functions have in this build, and
 * any other file is refused. To change the build, see tools/steam-host/README.md in the repository of the stand-in.
 */
public final class OfficialClientBuild {
    public static final String SHA256 = "021e8fedc09e7b8a47d59e9bcdecf500e7c76bcdf2980a8081adc4ab783696cb";
    public static final long SIZE = 37747996L;
    public static final String LIBRARY = "libsteamclient.so";

    /** Where Valve publishes it, among the parts of its client: a zip that starts after a few bytes of its own. */
    public static final String URL = "https://client-update.steamstatic.com/bins_androidarm64_linuxarm64.zip.c4ba08337562d6397c6c459a8e0b7d6f0ea04bb7";
    public static final int BEFORE_ZIP = 20;
    public static final String ENTRY = "androidarm64/libsteamclient.so";

    private OfficialClientBuild() {}
}
