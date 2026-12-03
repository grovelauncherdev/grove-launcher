package gg.grove.launcher.auth;

public enum AccountType {
    MICROSOFT("Microsoft"),
    ELY_BY("Ely.by"),
    OFFLINE("Локальный профиль");

    private final String label;

    AccountType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
