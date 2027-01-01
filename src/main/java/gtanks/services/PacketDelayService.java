package gtanks.services;

import gtanks.commands.Type;
import gtanks.main.netty.ProtocolTransfer;
import java.io.IOException;

/**
 * Отправляет пакеты клиенту без искусственной задержки.
 * Раньше каждый garage-пакет ждал 500 мс, из-за чего вход в гараж
 * складывался из двух волн задержки (около 1 секунды) и заметно тормозил.
 */
public final class PacketDelayService {
    private PacketDelayService() {
    }

    public static void send(ProtocolTransfer networker, Type type, String ... args) throws IOException {
        networker.send(type, args);
    }
}
