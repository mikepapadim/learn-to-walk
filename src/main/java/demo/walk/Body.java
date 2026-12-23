package demo.walk;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/**
 * A creature as somebody painted it: square cells, each soft or a muscle. The corners become points with a weight, the edges and
 * diagonals become springs. A muscle makes its springs longer and shorter.
 */
final class Body {

    static final int COLUMNS = 8;
    static final int ROWS = 5;
    static final int MOST_POINTS = (COLUMNS + 1) * (ROWS + 1);
    static final int MOST_SPRINGS = 2 * COLUMNS * ROWS + COLUMNS * (ROWS + 1) + (COLUMNS + 1) * ROWS;
    static final int MOST_MUSCLES = COLUMNS * ROWS;
    static final float CELL = 0.5f; // metres
    private static final int[][] EDGES = {{0, 1}, {2, 3}, {0, 2}, {1, 3}, {0, 3}, {1, 2}};

    /** @param corners four points: bottom left, bottom right, top left, top right @param muscle its number, or -1 */
    record Cell(int[] corners, int muscle) {
    }

    private static final class Spring {
        int first = -1;
        int second = -1;
    }

    final String painted;
    final int points;
    final int springs;
    final int muscles;
    final List<Cell> cells = new ArrayList<>();
    final FloatArray start = new FloatArray(2 * MOST_POINTS); // x and y of each point
    final IntArray ends = new IntArray(4 * MOST_SPRINGS); // two points and two muscles of each spring
    final FloatArray lengths = new FloatArray(MOST_SPRINGS);

    /** @param painted rows from the top, divided by /. S is soft, M a muscle, anything else is empty */
    Body(String painted) {
        String[] rows = painted.split("/");
        if (rows.length > ROWS) {
            throw new IllegalArgumentException("too high");
        }
        this.painted = painted;
        var numbers = new LinkedHashMap<Integer, Integer>();
        var found = new LinkedHashMap<List<Integer>, Spring>();
        int muscle = 0;
        for (int r = 0; r < rows.length; r++) {
            if (rows[r].length() > COLUMNS) {
                throw new IllegalArgumentException("too long");
            }
            for (int c = 0; c < rows[r].length(); c++) {
                char kind = rows[r].charAt(c);
                if (kind != 'S' && kind != 'M') {
                    continue;
                }
                int mine = kind == 'M' ? muscle++ : -1;
                var corners = new int[4];
                for (int k = 0; k < 4; k++) {
                    int place = (rows.length - 1 - r + k / 2) * (COLUMNS + 1) + c + k % 2;
                    corners[k] = numbers.computeIfAbsent(place, any -> numbers.size());
                }
                cells.add(new Cell(corners, mine));
                for (int[] edge : EDGES) { // two cells that touch share a spring
                    var spring = found.computeIfAbsent(List.of(corners[edge[0]], corners[edge[1]]), any -> new Spring());
                    if (spring.first < 0) {
                        spring.first = mine;
                    } else {
                        spring.second = mine;
                    }
                }
            }
        }
        if (muscle == 0) {
            throw new IllegalArgumentException("without a muscle it cannot move");
        }
        points = numbers.size();
        springs = found.size();
        muscles = muscle;
        int lowest = numbers.keySet().stream().mapToInt(place -> place / (COLUMNS + 1)).min().orElseThrow();
        numbers.forEach((place, point) -> {
            start.set(2 * point, place % (COLUMNS + 1) * CELL);
            start.set(2 * point + 1, (place / (COLUMNS + 1) - lowest) * CELL + 0.02f);
        });
        int s = 0;
        for (var entry : found.entrySet()) {
            int a = entry.getKey().get(0);
            int b = entry.getKey().get(1);
            ends.set(4 * s, a);
            ends.set(4 * s + 1, b);
            ends.set(4 * s + 2, entry.getValue().first < 0 ? muscles : entry.getValue().first); // the one after the last never moves
            ends.set(4 * s + 3, entry.getValue().second < 0 ? muscles : entry.getValue().second);
            lengths.set(s++, (float) Math.hypot(start.get(2 * a) - start.get(2 * b), start.get(2 * a + 1) - start.get(2 * b + 1)));
        }
    }

    /** Numbers in a brain for this body. */
    int weights() {
        return Life.NEURONS * (4 * points + Life.CLOCK + 1) + muscles * (Life.NEURONS + 1);
    }
}
