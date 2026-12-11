package common;


public enum TaskType {

    REVERSE("Reverse the string", 10, 30),
    PRIME("Is the number prime? (yes/no)", 10, 25),
    SORT("Sort the numbers ascending, e.g. 1,2,3", 15, 40),
    WORD_COUNT("Count the words in the text", 10, 30),
    PALINDROME("Is the word a palindrome? (yes/no)", 5, 20),
    MATH("Calculate the expression", 15, 30);

    private final String description;
    private final int defaultPoints;
    private final int defaultTimeLimit;

    TaskType(String description, int defaultPoints, int defaultTimeLimit) {
        this.description = description;
        this.defaultPoints = defaultPoints;
        this.defaultTimeLimit = defaultTimeLimit;
    }

    public String getDescription() {
        return description;
    }

    public int getDefaultPoints() {
        return defaultPoints;
    }

    public int getDefaultTimeLimit() {
        return defaultTimeLimit;
    }
}
