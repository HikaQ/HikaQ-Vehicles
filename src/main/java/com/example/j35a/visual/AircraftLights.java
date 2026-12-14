package com.example.j35a.visual;

/** Lighting policy uses recorded entity state only, with no wall-clock phase. */
public final class AircraftLights {
    public static final int AUTO=0, ON=1, OFF=2;
    private AircraftLights() {}
    public record State(boolean navigation,boolean landing) {}
    public static int validMode(int mode) { return mode>=AUTO&&mode<=OFF?mode:AUTO; }
    public static int nextMode(int mode) { return (validMode(mode)+1)%3; }
    public static State state(int mode,boolean pilot,boolean parked,int throttle,float gear) {
        boolean active=switch(validMode(mode)) {
            case ON -> true;
            case OFF -> false;
            default -> pilot||!parked||throttle>0;
        };
        // Lamps on the nose leg must be dark as the leg moves into its well.
        return new State(active,active&&Float.isFinite(gear)&&gear>=.995f);
    }
}
