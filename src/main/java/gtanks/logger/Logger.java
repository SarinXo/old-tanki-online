package gtanks.logger;

import org.apache.log4j.Level;

public class Logger {
    private static final org.apache.log4j.Logger LOG = org.apache.log4j.Logger.getLogger("gtanks");

    public static void log(String msg) {
        log(Type.INFO, msg);
    }

    public static void log(Type type, String msg) {
        LOG.log(toLevel(type), msg);
    }

    public static void debug(String msg) {
        debug(Type.INFO, msg);
    }

    public static void debug(Type type, String msg) {
        LOG.log(toLevel(type), msg);
    }

    private static Level toLevel(Type type) {
        switch (type) {
            case ERROR: return Level.ERROR;
            case WARNING: return Level.WARN;
            default: return Level.INFO;
        }
    }
}
