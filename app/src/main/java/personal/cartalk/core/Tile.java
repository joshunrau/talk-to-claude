package personal.cartalk.core;

/** What the car tile says. Pause ends the conversation; the tile stops saying "playing" the moment music starts. */
public final class Tile {
    public static final int IDLE = 0, STARTING = 1, TALKING = 2, STOPPING = 3, PROBLEM = 4;
    public enum Look { READY, LOADING, TALKING, ERROR }

    private Tile() {}

    public static Look look(int phase) {
        switch (phase) {
            case STARTING: return Look.LOADING;
            case TALKING: return Look.TALKING;
            case PROBLEM: return Look.ERROR;
            default: return Look.READY;
        }
    }
}
