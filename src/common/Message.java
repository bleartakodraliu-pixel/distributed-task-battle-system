package common;

import java.util.LinkedHashMap;
import java.util.Map;


public class Message {


    public static final String REGISTER = "REGISTER";           
    public static final String REGISTER_OK = "REGISTER_OK";    
    public static final String REGISTER_FAIL = "REGISTER_FAIL"; 
    public static final String HEARTBEAT = "HEARTBEAT";         
    public static final String TASK = "TASK";             
    public static final String ANSWER = "ANSWER";             
    public static final String RESULT = "RESULT";              
    public static final String INFO = "INFO";                   
    public static final String ERROR = "ERROR";              

    private final Map<String, String> fields = new LinkedHashMap<>();

    public Message(String type) {
        fields.put("type", type);
    }

    private Message() {
    }

    public String getType() {
        return fields.get("type");
    }

    public Message put(String key, Object value) {
        fields.put(key, String.valueOf(value));
        return this;
    }

    public String get(String key) {
        return fields.get(key);
    }

    public int getInt(String key, int defaultValue) {
        try {
            return Integer.parseInt(fields.get(key));
        } catch (Exception e) {
            return defaultValue;
        }
    }

   
    public String toJson() {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            if (!first) {
                sb.append(",");
            }
            sb.append("\"").append(escape(entry.getKey())).append("\":");
            sb.append("\"").append(escape(entry.getValue())).append("\"");
            first = false;
        }
        sb.append("}");
        return sb.toString();
    }

    
    public static Message fromJson(String json) {
        if (json == null) {
            throw new IllegalArgumentException("empty message");
        }
        json = json.trim();
        if (!json.startsWith("{") || !json.endsWith("}")) {
            throw new IllegalArgumentException("message is not JSON");
        }

        Message msg = new Message();
        int i = 1;
        while (true) {
            int keyStart = json.indexOf('"', i);
            if (keyStart == -1) {
                break;
            }
            StringBuilder key = new StringBuilder();
            i = readString(json, keyStart + 1, key);

            int colon = json.indexOf(':', i);
            int valueStart = colon == -1 ? -1 : json.indexOf('"', colon);
            if (valueStart == -1) {
                throw new IllegalArgumentException("bad JSON near key '" + key + "'");
            }
            StringBuilder value = new StringBuilder();
            i = readString(json, valueStart + 1, value);

            msg.fields.put(key.toString(), value.toString());
        }

        if (msg.getType() == null) {
            throw new IllegalArgumentException("message has no type");
        }
        return msg;
    }


    private static int readString(String s, int i, StringBuilder result) {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char next = s.charAt(i + 1);
                result.append(next == 'n' ? '\n' : next);
                i += 2;
            } else if (c == '"') {
                return i + 1;
            } else {
                result.append(c);
                i++;
            }
        }
        return i;
    }

    private static String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }

    @Override
    public String toString() {
        return toJson();
    }
}
