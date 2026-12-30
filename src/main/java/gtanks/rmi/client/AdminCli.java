package gtanks.rmi.client;

import gtanks.rmi.tools.ServerTools;
import java.rmi.NotBoundException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;

public final class AdminCli {
    private AdminCli() {
    }

    public static void main(String[] args) {
        if (args.length != 3 || !"setcry".equalsIgnoreCase(args[0])) {
            System.err.println("Usage: java -cp target/server.jar gtanks.rmi.client.AdminCli setcry <nickname> <value>");
            System.exit(2);
            return;
        }
        int value;
        try {
            value = Integer.parseInt(args[2]);
        } catch (NumberFormatException ex) {
            System.err.println("Value must be an integer.");
            System.exit(2);
            return;
        }
        try {
            Registry registry = LocateRegistry.getRegistry("localhost", 1099);
            ServerTools tools = null;
            try {
                tools = (ServerTools)registry.lookup("tools");
            } catch (NotBoundException ignored) {
                tools = (ServerTools)registry.lookup("rmi://localhost:5252/tools");
            }
            String result = tools.setCrystall(args[1], value);
            System.out.println(result);
            if (result.startsWith("Player not found") || result.startsWith("Crystal value") || result.startsWith("Usage")) {
                System.exit(1);
            }
        } catch (Exception ex) {
            System.err.println("setcry failed: " + ex.getMessage());
            System.exit(1);
        }
    }
}
