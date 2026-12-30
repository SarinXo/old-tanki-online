/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.rmi.server;

import gtanks.logger.Logger;
import gtanks.rmi.tools.impl.ServerToolsImpl;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;

public class RMIServer {
    // Сильные ссылки: без них GC может собрать реестр и закрыть порт 1099
    private static Registry registry;
    private static ServerToolsImpl tools;

    public static void run() {
        System.setProperty("java.rmi.server.hostname", "localhost");
        new Thread(() -> {
            try {
                tools = new ServerToolsImpl();
                registry = LocateRegistry.createRegistry(1099);
                registry.rebind("tools", tools);
                registry.rebind("rmi://localhost:5252/tools", tools);
                Logger.log("RMIServer started");
            } catch (Exception var3) {
                var3.printStackTrace();
            }
        }).start();
    }
}
