package gtanks.services;

import gtanks.commands.Type;
import gtanks.main.netty.ProtocolTransfer;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Задерживает garage-пакеты: старому Flash-клиенту нужно время, чтобы
 * корректно завершить боевую сцену перед инициализацией гаража.
 * Используется один общий daemon-поток, чтобы не плодить планировщики на игрока.
 */
public final class PacketDelayService {
    private static final long GARAGE_PACKET_DELAY_MS = 500L;
    private static final ScheduledExecutorService SCHEDULER = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "garage-packet-delay");
        thread.setDaemon(true);
        return thread;
    });

    private PacketDelayService() {
    }

    public static void send(ProtocolTransfer networker, Type type, String ... args) throws IOException {
        if (type == Type.GARAGE) {
            String[] delayedArgs = Arrays.copyOf(args, args.length);
            SCHEDULER.schedule(() -> {
                try {
                    networker.send(type, delayedArgs);
                } catch (IOException ignored) {
                }
            }, GARAGE_PACKET_DELAY_MS, TimeUnit.MILLISECONDS);
            return;
        }
        networker.send(type, args);
    }
}
