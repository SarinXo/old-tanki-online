/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.main.netty;

import gtanks.main.netty.ProtocolTransfer;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jboss.netty.channel.ChannelHandlerContext;
import org.jboss.netty.channel.MessageEvent;

public class NettyUsersHandlerController {
    private final Map<ChannelHandlerContext, ProtocolTransfer> transfers = new ConcurrentHashMap<ChannelHandlerContext, ProtocolTransfer>();

    public void onClientConnected(ChannelHandlerContext ctx) {
        this.transfers.put(ctx, new ProtocolTransfer(ctx.getChannel(), ctx));
    }

    public void onClientDisconnect(ChannelHandlerContext ctx) {
        ProtocolTransfer transfer = this.transfers.remove(ctx);
        if (transfer != null) {
            transfer.onDisconnect();
        }
    }

    public void onMessageRecived(ChannelHandlerContext ctx, MessageEvent msg) {
        if (!(msg.getMessage() instanceof String)) {
            return;
        }
        ProtocolTransfer transfer = this.transfers.get(ctx);
        if (transfer != null) {
            transfer.decryptProtocol((String)msg.getMessage());
        }
    }
}
