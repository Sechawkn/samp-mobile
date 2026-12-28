package com.sampmobile.launcher.gamedata;

public enum PackageType {
    LITE("lite"),
    FULL("full");

    public final String id;

    PackageType(String id) {
        this.id = id;
    }

    public static PackageType fromId(String id) {
        for (PackageType type : values()) {
            if (type.id.equals(id)) return type;
        }
        return null;
    }
}
