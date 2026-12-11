package common;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.Enumeration;
import java.util.Scanner;


public class Config {


    public static final int COORDINATOR_PORT = 5000;   
    public static final int RMI_REGISTRY_PORT = 1099;  
    public static final int RMI_OBJECT_PORT = 1100;    
    public static final String RMI_NAME = "Scoreboard";


    public static final String ROLE_TASK = "TASK_SERVICE";
    public static final String ROLE_SOLVER = "SOLVER";
    public static final String ROLE_SCORE = "SCORE_SERVICE";

    public static final int HEARTBEAT_INTERVAL = 5000;  
    public static final int HEARTBEAT_TIMEOUT = 15000;  


    public static final int NETWORK_DELAY_TOLERANCE = 2;


    public static String getArg(String[] args, int index, Scanner sc, String question, String defaultValue) {
        if (args.length > index) {
            return args[index];
        }
        System.out.print(question + " [" + defaultValue + "]: ");
        String line = sc.hasNextLine() ? sc.nextLine().trim() : "";
        return line.isEmpty() ? defaultValue : line;
    }

  
    public static String hostOf(String address) {
        int colon = address.lastIndexOf(':');
        return colon == -1 ? address.trim() : address.substring(0, colon).trim();
    }


    public static int portOf(String address) {
        int colon = address.lastIndexOf(':');
        if (colon == -1) {
            return COORDINATOR_PORT;
        }
        try {
            return Integer.parseInt(address.substring(colon + 1).trim());
        } catch (NumberFormatException e) {
            Log.error("Invalid port in '" + address + "', using " + COORDINATOR_PORT);
            return COORDINATOR_PORT;
        }
    }


    public static String getLocalIp() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface ni = interfaces.nextElement();
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) {
                    continue;
                }
                Enumeration<InetAddress> addresses = ni.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (address instanceof Inet4Address && address.isSiteLocalAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (SocketException e) {
        
        }
        return "127.0.0.1";
    }
}
