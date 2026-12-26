package gtanks.battles.bots;

import java.util.concurrent.atomic.AtomicInteger;

public final class BotNameGenerator {

    private static final AtomicInteger NEXT_ID = new AtomicInteger(1);

    private BotNameGenerator() {
    }

    public static String nextName() {
        return "BOT_" + NEXT_ID.getAndIncrement();
    }
}
