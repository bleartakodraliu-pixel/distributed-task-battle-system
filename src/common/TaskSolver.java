package common;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;


public class TaskSolver {

    public static String solve(TaskType type, String content) {
        switch (type) {
            case REVERSE:
                return new StringBuilder(content).reverse().toString();
            case PRIME:
                return isPrime(Long.parseLong(content.trim())) ? "yes" : "no";
            case SORT:
                return sortNumbers(content);
            case WORD_COUNT:
                return String.valueOf(countWords(content));
            case PALINDROME:
                return isPalindrome(content) ? "yes" : "no";
            case MATH:
                return String.valueOf(calculate(content));
            default:
                throw new IllegalArgumentException("unknown task type: " + type);
        }
    }


    public static boolean isCorrect(TaskType type, String content, String answer) {
        if (answer == null) {
            return false;
        }
        String expected = normalize(type, solve(type, content));
        return expected.equals(normalize(type, answer));
    }


    private static String normalize(TaskType type, String text) {
        String s = text.trim().toLowerCase();
        if (type == TaskType.PRIME || type == TaskType.PALINDROME) {
            if (s.equals("po") || s.equals("y") || s.equals("true")) {
                return "yes";
            }
            if (s.equals("jo") || s.equals("n") || s.equals("false")) {
                return "no";
            }
        }
        if (type == TaskType.SORT) {
            s = s.replace(" ", "");
        }
        return s;
    }

    private static boolean isPrime(long n) {
        if (n < 2) {
            return false;
        }
        for (long i = 2; i * i <= n; i++) {
            if (n % i == 0) {
                return false;
            }
        }
        return true;
    }


    private static String sortNumbers(String content) {
        String[] parts = content.split(",");
        int[] numbers = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            numbers[i] = Integer.parseInt(parts[i].trim());
        }
        Arrays.sort(numbers);

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < numbers.length; i++) {
            if (i > 0) {
                sb.append(",");
            }
            sb.append(numbers[i]);
        }
        return sb.toString();
    }

    private static int countWords(String text) {
        String t = text.trim();
        if (t.isEmpty()) {
            return 0;
        }
        return t.split("\\s+").length;
    }

    private static boolean isPalindrome(String word) {
        String w = word.replace(" ", "").toLowerCase();
        return new StringBuilder(w).reverse().toString().equals(w);
    }

 
    private static int calculate(String expression) {
        String[] tokens = expression.trim().split("\\s+");
        if (tokens.length % 2 == 0) {
            throw new IllegalArgumentException("invalid expression: " + expression);
        }

        List<Integer> numbers = new ArrayList<>();
        List<String> operators = new ArrayList<>();
        numbers.add(Integer.parseInt(tokens[0]));

        for (int i = 1; i < tokens.length; i += 2) {
            String op = tokens[i];
            int next = Integer.parseInt(tokens[i + 1]);
            int last = numbers.size() - 1;
            if (op.equals("*")) {
                numbers.set(last, numbers.get(last) * next);
            } else if (op.equals("/")) {
                numbers.set(last, numbers.get(last) / next);
            } else if (op.equals("+") || op.equals("-")) {
                operators.add(op);
                numbers.add(next);
            } else {
                throw new IllegalArgumentException("unknown operator: " + op);
            }
        }


        int result = numbers.get(0);
        for (int i = 0; i < operators.size(); i++) {
            if (operators.get(i).equals("+")) {
                result += numbers.get(i + 1);
            } else {
                result -= numbers.get(i + 1);
            }
        }
        return result;
    }
}
