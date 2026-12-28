package com.scryhat.entityskills;

public record Warning(long start, int ticks, float radius, float arc, float yaw) {
    public static final Warning NONE = new Warning(0, 0, 0, 0, 0);

    public boolean active(long now) {
        return ticks > 0 && now - start < ticks;
    }
}
