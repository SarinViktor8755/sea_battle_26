package com.sea.battle.lite.battleScreen;

import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;

import java.util.*;

/**
 * Advanced AI for Battleship (Sea Battle)
 *
 * Key behaviors:
 *  - Search mode: probability heatmap based on all valid placements of remaining ships.
 *  - Target mode: when there are OPEN_WOUND cells, only placements that cover the whole hit-cluster are counted,
 *    so AI shoots where the ship can actually fit.
 *  - Optional "no-adjacent" rule: after a ship is sunk (OPEN_DEATH cluster), all 8-neighbors are treated as water.
 *  - Difficulty controls: EASY/MEDIUM/HARD/EXPERT tune randomness and heuristics.
 *
 * This class is intentionally self-contained and depends only on Cell[][] + CELL_TYPE + Coordinates.
 */
public class AdvancedAI {

    public enum Difficulty {
        EASY, MEDIUM, HARD, EXPERT
    }

    private enum K { UNKNOWN, MISS, HIT, SUNK }

    // Default classic fleet: 1x4, 2x3, 3x2, 4x1
    // If your game uses a different fleet, adjust here.
    private static final List<Integer> DEFAULT_FLEET =
        Arrays.asList(4, 3, 3, 2, 2, 2, 1, 1, 1, 1);

    // AI config/state
    private Difficulty difficulty = Difficulty.MEDIUM;
    private boolean adaptiveEnabled = true;
    private float adaptiveDifficulty = 0.5f; // 0-1 range

    // If ships cannot touch (classic "Морской бой"), this makes AI much stronger.
    // Set false if your rules allow touching.
    private boolean enforceNoAdjacentRule = true;

    // Remaining ships (player's fleet from AI perspective), updated when sunk clusters appear.
    private final ArrayList<Integer> remainingShips = new ArrayList<>();

    // Track already-processed sunk clusters so we update remainingShips only once.
    private final HashSet<String> processedSunkClusters = new HashSet<>();

    private final Random rng = new Random();

    // Internal helper class for coordinates with utility methods
    private static class P {
        final int row, col;
        P(int r, int c) { row = r; col = c; }
        @Override
        public boolean equals(Object o) {
            if (!(o instanceof P)) return false;
            P p = (P) o;
            return row == p.row && col == p.col;
        }
        @Override
        public int hashCode() { return row * 31 + col; }
        @Override
        public String toString() { return "(" + row + "," + col + ")"; }
    }

    public AdvancedAI() {
        reset();
    }

    public void setDifficulty(Difficulty difficulty) {
        if (difficulty != null) this.difficulty = difficulty;
        // Map difficulty to adaptive value
        switch (difficulty) {
            case EASY: adaptiveDifficulty = 0.3f; break;
            case MEDIUM: adaptiveDifficulty = 0.5f; break;
            case HARD: adaptiveDifficulty = 0.7f; break;
            case EXPERT: adaptiveDifficulty = 0.95f; break;
        }
    }

    public void setAdaptiveDifficulty(float value) {
        adaptiveDifficulty = Math.max(0.0f, Math.min(1.0f, value));
    }

    public Difficulty getDifficulty() {
        return difficulty;
    }

    public void enableAdaptiveLogic() {
        adaptiveEnabled = true;
    }

    public void disableAdaptiveLogic() {
        adaptiveEnabled = false;
    }

    public void setEnforceNoAdjacentRule(boolean enforce) {
        this.enforceNoAdjacentRule = enforce;
    }

    public void reset() {
        remainingShips.clear();
        remainingShips.addAll(DEFAULT_FLEET);
        processedSunkClusters.clear();
    }

    /**
     * Convert game field to internal K representation
     */
    private K[][] toKnown(Cell[][] field) {
        K[][] board = new K[10][10];
        for (int r = 0; r < 10; r++) {
            for (int c = 0; c < 10; c++) {
                byte tip = field[r][c].getTip();
                if (tip == CELL_TYPE.OPEN_FREE) board[r][c] = K.MISS;
                else if (tip == CELL_TYPE.OPEN_WOUND) board[r][c] = K.HIT;
                else if (tip == CELL_TYPE.OPEN_DEATH) board[r][c] = K.SUNK;
                else board[r][c] = K.UNKNOWN;
            }
        }
        return board;
    }

    /**
     * Process sunk ships to infer water and update remaining fleet
     */
    private void processSunkShips(K[][] board, boolean[][] inferredWater) {
        // Clear inferred water
        for (int r = 0; r < 10; r++) {
            Arrays.fill(inferredWater[r], false);
        }

        // Find sunk clusters not yet processed
        for (int r = 0; r < 10; r++) {
            for (int c = 0; c < 10; c++) {
                if (board[r][c] == K.SUNK && !processedSunkClusters.contains(r + "," + c)) {
                    // Mark entire cluster as processed
                    List<P> cluster = new ArrayList<>();
                    collectSunkCluster(board, r, c, new boolean[10][10], cluster);

                    // Update remaining ships
                    int clusterSize = cluster.size();
                    if (clusterSize > 0) {
                        Integer sizeObj = clusterSize;
                        remainingShips.remove(sizeObj);
                        // Mark all cells in cluster as processed
                        for (P p : cluster) {
                            processedSunkClusters.add(p.row + "," + p.col);
                        }

                        // Infer water around sunk ship (no-adjacent rule)
                        if (enforceNoAdjacentRule) {
                            for (P p : cluster) {
                                for (int dr = -1; dr <= 1; dr++) {
                                    for (int dc = -1; dc <= 1; dc++) {
                                        int nr = p.row + dr;
                                        int nc = p.col + dc;
                                        if (nr >= 0 && nr < 10 && nc >= 0 && nc < 10) {
                                            if (board[nr][nc] == K.UNKNOWN) {
                                                inferredWater[nr][nc] = true;
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Collect all connected SUNK cells
     */
    private void collectSunkCluster(K[][] board, int r, int c, boolean[][] visited, List<P> cluster) {
        if (r < 0 || r >= 10 || c < 0 || c >= 10 || visited[r][c]) return;
        if (board[r][c] != K.SUNK) return;

        visited[r][c] = true;
        cluster.add(new P(r, c));

        // Check 4-directional connectivity
        collectSunkCluster(board, r-1, c, visited, cluster);
        collectSunkCluster(board, r+1, c, visited, cluster);
        collectSunkCluster(board, r, c-1, visited, cluster);
        collectSunkCluster(board, r, c+1, visited, cluster);
    }

    /**
     * Find the largest cluster of HIT cells
     */
    private List<P> findLargestHitCluster(K[][] board) {
        boolean[][] visited = new boolean[10][10];
        List<P> largest = new ArrayList<>();

        for (int r = 0; r < 10; r++) {
            for (int c = 0; c < 10; c++) {
                if (board[r][c] == K.HIT && !visited[r][c]) {
                    List<P> current = new ArrayList<>();
                    collectHitCluster(board, r, c, visited, current);
                    if (current.size() > largest.size()) {
                        largest = current;
                    }
                }
            }
        }
        return largest;
    }

    /**
     * Collect all connected HIT cells
     */
    private void collectHitCluster(K[][] board, int r, int c, boolean[][] visited, List<P> cluster) {
        if (r < 0 || r >= 10 || c < 0 || c >= 10 || visited[r][c]) return;
        if (board[r][c] != K.HIT) return;

        visited[r][c] = true;
        cluster.add(new P(r, c));

        // Check 4-directional connectivity
        collectHitCluster(board, r-1, c, visited, cluster);
        collectHitCluster(board, r+1, c, visited, cluster);
        collectHitCluster(board, r, c-1, visited, cluster);
        collectHitCluster(board, r, c+1, visited, cluster);
    }

    /**
     * Build probability heatmap
     */
    private int[][] buildHeatMap(K[][] board, List<Integer> ships, List<P> hitCluster) {
        int[][] heat = new int[10][10];

        // If we have a hit cluster, only consider placements that cover the entire cluster
        if (!hitCluster.isEmpty()) {
            // Try to fit ships that can cover the cluster
            int minSize = hitCluster.size();
            int maxSize = 4; // Largest ship

            for (int size : ships) {
                if (size < minSize) continue;

                // Try all placements that could cover the cluster
                for (int r = 0; r < 10; r++) {
                    for (int c = 0; c < 10; c++) {
                        // Horizontal placement
                        if (c + size <= 10) {
                            boolean coversCluster = true;
                            for (P p : hitCluster) {
                                if (p.row != r || p.col < c || p.col >= c + size) {
                                    coversCluster = false;
                                    break;
                                }
                            }
                            if (coversCluster && canPlaceShip(board, r, c, size, true)) {
                                for (int i = 0; i < size; i++) {
                                    if (board[r][c+i] == K.UNKNOWN) {
                                        heat[r][c+i]++;
                                    }
                                }
                            }
                        }

                        // Vertical placement
                        if (r + size <= 10) {
                            boolean coversCluster = true;
                            for (P p : hitCluster) {
                                if (p.col != c || p.row < r || p.row >= r + size) {
                                    coversCluster = false;
                                    break;
                                }
                            }
                            if (coversCluster && canPlaceShip(board, r, c, size, false)) {
                                for (int i = 0; i < size; i++) {
                                    if (board[r+i][c] == K.UNKNOWN) {
                                        heat[r+i][c]++;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Search mode: consider all valid placements of remaining ships
            for (int size : ships) {
                for (int r = 0; r < 10; r++) {
                    for (int c = 0; c < 10; c++) {
                        // Horizontal
                        if (c + size <= 10 && canPlaceShip(board, r, c, size, true)) {
                            for (int i = 0; i < size; i++) {
                                if (board[r][c+i] == K.UNKNOWN) {
                                    heat[r][c+i]++;
                                }
                            }
                        }

                        // Vertical
                        if (r + size <= 10 && canPlaceShip(board, r, c, size, false)) {
                            for (int i = 0; i < size; i++) {
                                if (board[r+i][c] == K.UNKNOWN) {
                                    heat[r+i][c]++;
                                }
                            }
                        }
                    }
                }
            }
        }

        return heat;
    }

    /**
     * Check if a ship can be placed without overlapping known obstacles
     */
    private boolean canPlaceShip(K[][] board, int r, int c, int size, boolean horizontal) {
        if (horizontal) {
            for (int i = 0; i < size; i++) {
                if (board[r][c+i] == K.MISS || board[r][c+i] == K.SUNK) {
                    return false;
                }
            }
        } else {
            for (int i = 0; i < size; i++) {
                if (board[r+i][c] == K.MISS || board[r+i][c] == K.SUNK) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Choose best shot based on heatmap and difficulty
     */
    private Coordinates chooseShot(K[][] board, int[][] heat, List<Integer> ships, List<P> hitCluster) {
        List<P> candidates = new ArrayList<>();
        int maxHeat = 0;

        // Find cells with highest probability
        for (int r = 0; r < 10; r++) {
            for (int c = 0; c < 10; c++) {
                if (board[r][c] == K.UNKNOWN && heat[r][c] > 0) {
                    if (heat[r][c] > maxHeat) {
                        maxHeat = heat[r][c];
                        candidates.clear();
                        candidates.add(new P(r, c));
                    } else if (heat[r][c] == maxHeat) {
                        candidates.add(new P(r, c));
                    }
                }
            }
        }

        // If no candidates from probability, pick any unknown cell
        if (candidates.isEmpty()) {
            for (int r = 0; r < 10; r++) {
                for (int c = 0; c < 10; c++) {
                    if (board[r][c] == K.UNKNOWN) {
                        candidates.add(new P(r, c));
                    }
                }
            }
        }

        // If still no candidates (shouldn't happen), return random
        if (candidates.isEmpty()) {
            Coordinates coord = new Coordinates();
            coord.setX((byte)(rng.nextInt(10)));
            coord.setY((byte)(rng.nextInt(10)));
            return coord;
        }

        // Apply difficulty-based randomness
        float randomFactor = getRandomnessFactor();
        if (rng.nextFloat() < randomFactor) {
            // Random choice among candidates
            P p = candidates.get(rng.nextInt(candidates.size()));
            Coordinates coord = new Coordinates();
            coord.setX((byte)p.row);
            coord.setY((byte)p.col);
            return coord;
        } else {
            // Choose best candidate (with tie-breaking heuristics)
            P best = chooseBestCandidate(candidates, board, hitCluster);
            Coordinates coord = new Coordinates();
            coord.setX((byte)best.row);
            coord.setY((byte)best.col);
            return coord;
        }
    }

    /**
     * Get randomness factor based on difficulty
     */
    private float getRandomnessFactor() {
        if (!adaptiveEnabled) {
            return 0.1f; // Base randomness
        }

        // Higher adaptiveDifficulty = less randomness
        return 0.1f + (0.3f * (1.0f - adaptiveDifficulty));
    }

    /**
     * Choose best candidate with tie-breaking
     */
    private P chooseBestCandidate(List<P> candidates, K[][] board, List<P> hitCluster) {
        // If we're in target mode, prioritize cells adjacent to hits
        if (!hitCluster.isEmpty()) {
            // Check for cells adjacent to hit cluster
            for (P candidate : candidates) {
                for (P hit : hitCluster) {
                    if ((Math.abs(candidate.row - hit.row) == 1 && candidate.col == hit.col) ||
                        (Math.abs(candidate.col - hit.col) == 1 && candidate.row == hit.row)) {
                        return candidate;
                    }
                }
            }
        }

        // Otherwise use pattern-based selection (checkerboard parity helps efficiency)
        List<P> parityCandidates = new ArrayList<>();
        for (P p : candidates) {
            if ((p.row + p.col) % 2 == 0) { // Even parity
                parityCandidates.add(p);
            }
        }

        if (!parityCandidates.isEmpty()) {
            return parityCandidates.get(rng.nextInt(parityCandidates.size()));
        }

        // Fallback to random from candidates
        return candidates.get(rng.nextInt(candidates.size()));
    }

    /**
     * Main entry: choose next shot coordinate (x=row, y=col).
     */
    public Coordinates makeMove(Cell[][] playerFieldMatrix) {
        if (playerFieldMatrix == null || playerFieldMatrix.length != 10) {
            return randomFallback(playerFieldMatrix);
        }

        K[][] board = toKnown(playerFieldMatrix);

        // Update remaining ships and inferred water around sunk ships (optional no-adjacent rule)
        boolean[][] inferredWater = new boolean[10][10];
        processSunkShips(board, inferredWater);

        // Convert inferred water into virtual MISS to tighten placements and to avoid shooting there.
        if (enforceNoAdjacentRule) {
            for (int r = 0; r < 10; r++) {
                for (int c = 0; c < 10; c++) {
                    if (inferredWater[r][c] && board[r][c] == K.UNKNOWN) {
                        board[r][c] = K.MISS;
                    }
                }
            }
        }

        // Target mode if we have open wounds
        List<P> hitCluster = findLargestHitCluster(board);

        // Build heatmap based on remaining ships and current hits
        int[][] heat = buildHeatMap(board, remainingShips, hitCluster);

        // Choose best shot according to difficulty
        return chooseShot(board, heat, remainingShips, hitCluster);
    }

    /**
     * Fallback: random cell
     */
    private Coordinates randomFallback(Cell[][] field) {
        Coordinates coord = new Coordinates();
        if (field == null || field.length == 0) {
            coord.setX((byte)0);
            coord.setY((byte)0);
            return coord;
        }

        List<P> unknowns = new ArrayList<>();
        for (int r = 0; r < 10; r++) {
            for (int c = 0; c < 10; c++) {
                if (field[r][c].getTip() == CELL_TYPE.UNOPENED ||
                    field[r][c].getTip() == CELL_TYPE.UNOPENED_OCCUPIED) {
                    unknowns.add(new P(r, c));
                }
            }
        }

        if (unknowns.isEmpty()) {
            coord.setX((byte)(rng.nextInt(10)));
            coord.setY((byte)(rng.nextInt(10)));
        } else {
            P p = unknowns.get(rng.nextInt(unknowns.size()));
            coord.setX((byte)p.row);
            coord.setY((byte)p.col);
        }
        return coord;
    }

    /**
     * Update AI with result of a shot (for learning/adaptive behavior)
     */
    public void updateHitResult(int row, int col, Cell[][] field, boolean wasHit) {
        if (adaptiveEnabled) {
            // Simple adaptive logic: adjust difficulty based on hit/miss ratio
            // In a more advanced implementation, you'd track success rate and adjust
            if (wasHit) {
                // Slightly increase difficulty on hit
                adaptiveDifficulty = Math.min(1.0f, adaptiveDifficulty + 0.02f);
            } else {
                // Slightly decrease difficulty on miss
                adaptiveDifficulty = Math.max(0.0f, adaptiveDifficulty - 0.01f);
            }
        }
    }
}
