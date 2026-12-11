package common;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;


public class Log {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static String serviceName = "APP";

    public static void init(String name) {
        serviceName = name;
    }

    public static synchronized void info(String message) {
        System.out.println("[" + LocalTime.now().format(TIME_FORMAT) + "] [" + serviceName + "] " + message);
    }

    public static synchronized void error(String message) {
        System.out.println("[" + LocalTime.now().format(TIME_FORMAT) + "] [" + serviceName + "] ERROR: " + message);
    }
}
