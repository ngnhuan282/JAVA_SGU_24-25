package com.loopy.shoestore.domain;

public enum CustomerTier {
    STANDARD("Thường", 0),
    SILVER("Bạc", 100),
    GOLD("Vàng", 500);

    private final String displayName;
    private final int minPoints;

    CustomerTier(String displayName, int minPoints) {
        this.displayName = displayName;
        this.minPoints = minPoints;
    }

    public String getDisplayName() {
        return displayName;
    }

    public int getMinPoints() {
        return minPoints;
    }

    public static CustomerTier fromPoints(int points) {
        if (points >= GOLD.minPoints) {
            return GOLD;
        }
        if (points >= SILVER.minPoints) {
            return SILVER;
        }
        return STANDARD;
    }
}
