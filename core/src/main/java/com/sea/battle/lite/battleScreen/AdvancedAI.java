package com.sea.battle.lite.battleScreen;

import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Advanced AI for "Sea Battle" (Battleship).
 *
 * Coordinate convention (matches your BattleScreen):
 *   Coordinates.x == row (0..9)
 *   Coordinates.y == col (0..9)
 *
 * Features:
 *  - Search mode: probability heatmap from all valid placements of remaining ships.
 *  - Target mode: only placements that cover the current OPEN_WOUND cluster (ship-fitting logic).
 *  - Edge preference: constant mild bias + stronger bias after a cold streak of misses.
 *  - Memory across matches: STATIC global queue/heatmap (sliding window).
 *
 * User requirement:
 *  - On EASY or MEDIUM: do NOT use GLOBAL memory (and we also do not store it).
 *  - On HARD or EXPERT: use GLOBAL memory (and store it when ships are sunk).
 *
 * Anti-freeze:
 *  - makeMove() never returns an already opened cell.
 *  - if no legal targets remain => returns null.
 *
 * Compatibility with BattleScreen:
 *  - setAdaptiveDifficulty(float)
 *  - updateHitResult(int,int,Cell[][],boolean)
 */
public class AdvancedAI {

    public enum Difficulty { EASY, MEDIUM, HARD, EXPERT }

    private enum K { UNKNOWN, MISS, HIT, SUNK }

    // ----------------- GLOBAL (STATIC) MEMORY ACROSS MATCHES -----------------
    // Fixed-size queue + heatmap; "sliding window" over last N remembered sunk-cells.
    private static final int GLOBAL_MEMORY_QUEUE_MAX = 160;
    private static final ArrayDeque<Integer> GLOBAL_MEMORY_QUEUE = new ArrayDeque<>();
    private static final int[][] GLOBAL_MEMORY_HEAT = new int[10][10];

    /** Optional: wipe learning across matches. */
    public static void clearGlobalMemory() {
        GLOBAL_MEMORY_QUEUE.clear();
        for (int r = 0; r < 10; r++) Arrays.fill(GLOBAL_MEMORY_HEAT[r], 0);
    }

    private static int packCell(int row, int col) { return row * 10 + col; }

    private static void rememberGlobalCell(int row, int col) {
        if (row < 0 || row > 9 || col < 0 || col > 9) return;

        GLOBAL_MEMORY_QUEUE.addLast(packCell(row, col));
        GLOBAL_MEMORY_HEAT[row][col] = Math.min(Integer.MAX_VALUE - 1, GLOBAL_MEMORY_HEAT[row][col] + 1);

        while (GLOBAL_MEMORY_QUEUE.size() > GLOBAL_MEMORY_QUEUE_MAX) {
            int v = GLOBAL_MEMORY_QUEUE.removeFirst();
            int r = v / 10;
            int c = v % 10;
            if (r >= 0 && r < 10 && c >= 0 && c < 10 && GLOBAL_MEMORY_HEAT[r][c] > 0) {
                GLOBAL_MEMORY_HEAT[r][c]--;
            }
        }
    }

    // ----------------- Instance state -----------------

    // Classic fleet: 1x4, 2x3, 3x2, 4x1
    private static final List<Integer> DEFAULT_FLEET =
        Arrays.asList(4, 3, 3, 2, 2, 2, 1, 1, 1, 1);

    private Difficulty difficulty = Difficulty.MEDIUM;

    private boolean adaptiveEnabled = true;
    private float adaptiveDifficultyFactor = 1.0f; // 0..1 (1 = minimum randomness)

    private boolean enforceNoAdjacentRule = true;

    private final ArrayList<Integer> remainingShips = new ArrayList<>();
    private final HashSet<String> processedSunkClusters = new HashSet<>();

    // Cold streak: misses since last hit (search mode)
    private int missesSinceLastHit = 0;

    // Optional RNG
    private final Random rng = new Random();

    public AdvancedAI() { reset(); }

    // ----------------- Public API -----------------

    public void setDifficulty(Difficulty d) { if (d != null) difficulty = d; }

    public Difficulty getDifficulty() { return difficulty; }

    public void enableAdaptiveLogic() { adaptiveEnabled = true; }

    public void disableAdaptiveLogic() { adaptiveEnabled = false; }

    public boolean isAdaptiveLogicEnabled() { return adaptiveEnabled; }

    public void setEnforceNoAdjacentRule(boolean enforce) { enforceNoAdjacentRule = enforce; }

    public void setAdaptiveDifficulty(float factor) {
        if (Float.isNaN(factor) || Float.isInfinite(factor)) return;
        adaptiveDifficultyFactor = clamp01(factor);
    }

    public void reset() {
        remainingShips.clear();
        remainingShips.addAll(DEFAULT_FLEET);
        processedSunkClusters.clear();
        missesSinceLastHit = 0;
    }

    public void updateHitResult(int row, int col, Cell[][] fieldMatrix, boolean wasHit) {
        // Cold streak tracking (search mode shifts toward borders if misses accumulate)
        if (wasHit) missesSinceLastHit = 0;
        else missesSinceLastHit = Math.min(9999, missesSinceLastHit + 1);

        if (fieldMatrix == null || fieldMatrix.length != 10) return;

        // Eagerly process sunk clusters (also updates remainingShips and memory)
        K[][] board = toKnown(fieldMatrix);
        boolean[][] inferred = new boolean[10][10];
        processSunkShips(board, inferred);
    }

    /**
     * Choose next target.
     * Returns Coordinates(x=row, y=col) for an UNOPENED cell, or null if no targets remain.
     */
    public Coordinates makeMove(Cell[][] playerFieldMatrix) {
        if (!hasAnyUnopened(playerFieldMatrix)) return null;

        K[][] board = toKnown(playerFieldMatrix);

        // Update remaining ships & mark inferred water around SUNK ships
        boolean[][] inferredWater = new boolean[10][10];
        processSunkShips(board, inferredWater);

        if (enforceNoAdjacentRule) {
            for (int r = 0; r < 10; r++) {
                for (int c = 0; c < 10; c++) {
                    if (inferredWater[r][c] && board[r][c] == K.UNKNOWN) board[r][c] = K.MISS;
                }
            }
        }

        List<P> hitCluster = findLargestHitCluster(board);
        if (hitCluster != null && !hitCluster.isEmpty()) missesSinceLastHit = 0;

        int[][] heat = buildHeatMap(board, remainingShips, hitCluster);

        Coordinates choice = chooseShot(board, heat, remainingShips, hitCluster);

        // Hard safety: ensure returned cell is really unopened in the real matrix
        if (choice == null) return findAnyUnopened(playerFieldMatrix);

        int rr = choice.getX() & 0xFF;
        int cc = choice.getY() & 0xFF;
        if (!isUnopened(playerFieldMatrix, rr, cc)) {
            return findAnyUnopened(playerFieldMatrix);
        }

        return choice;
    }

    // ----------------- Selection logic -----------------

    private Coordinates chooseShot(K[][] board, int[][] heat, List<Integer> ships, List<P> hitCluster) {
        boolean targetMode = hitCluster != null && !hitCluster.isEmpty();

        // 1) Memory shot (search mode only; HARD/EXPERT only)
        if (!targetMode && (difficulty == Difficulty.HARD || difficulty == Difficulty.EXPERT)) {
            float memoryShotChance;
            switch (difficulty) {
                case HARD:   memoryShotChance = 0.14f; break;
                case EXPERT: memoryShotChance = 0.18f; break;
                default:     memoryShotChance = 0.14f; break;
            }
            memoryShotChance *= (0.6f + 0.4f * adaptiveDifficultyFactor);

            if (memoryShotChance > 0f && rng.nextFloat() < memoryShotChance) {
                P best = bestGlobalMemoryCell(board);
                if (best != null) return coordRC(best.r, best.c);
            }
        }

        // 2) Difficulty-based randomness (scaled down as adaptiveDifficultyFactor increases)
        float randomScale = (1f - adaptiveDifficultyFactor);

        if (difficulty == Difficulty.EASY) {
            float p = (adaptiveEnabled ? 0.35f : 0.15f) * randomScale;
            if (p > 0f && rng.nextFloat() < p) {
                Coordinates c = randomReasonable(board, ships);
                if (c != null) return c;
            }
        } else if (difficulty == Difficulty.MEDIUM) {
            float p = 0.10f * randomScale;
            if (adaptiveEnabled && p > 0f && rng.nextFloat() < p) {
                Coordinates c = randomReasonable(board, ships);
                if (c != null) return c;
            }
        }

        // 3) Pick max heat among UNKNOWN (optionally parity in search mode)
        int maxLen = 1;
        for (int L : ships) maxLen = Math.max(maxLen, L);
        boolean useParity = (!targetMode) && maxLen > 1 && difficulty != Difficulty.EASY;

        int bestScore = -1;
        ArrayList<P> bestCells = new ArrayList<>();

        for (int r = 0; r < 10; r++) {
            for (int c = 0; c < 10; c++) {
                if (board[r][c] != K.UNKNOWN) continue;
                if (useParity && (((r + c) & 1) != 0)) continue;

                int s = heat[r][c];
                if (s > bestScore) {
                    bestScore = s;
                    bestCells.clear();
                    bestCells.add(new P(r, c));
                } else if (s == bestScore) {
                    bestCells.add(new P(r, c));
                }
            }
        }

        // Parity fallback
        if (bestCells.isEmpty()) {
            bestScore = -1;
            for (int r = 0; r < 10; r++) {
                for (int c = 0; c < 10; c++) {
                    if (board[r][c] != K.UNKNOWN) continue;
                    int s = heat[r][c];
                    if (s > bestScore) {
                        bestScore = s;
                        bestCells.clear();
                        bestCells.add(new P(r, c));
                    } else if (s == bestScore) {
                        bestCells.add(new P(r, c));
                    }
                }
            }
        }

        if (bestCells.isEmpty()) return null;

        // Tie-breakers:
        // - Search: prefer diagonal/X and then distance to center
        // - Target: prefer ends of hit cluster
        P pick;
        if (!targetMode) {
            pick = pickSearchTieBreaker(bestCells);
        } else {
            P end = pickTargetEndCell(board, heat, hitCluster, bestCells);
            pick = (end != null) ? end : bestCells.get(rng.nextInt(bestCells.size()));
        }

        return coordRC(pick.r, pick.c);
    }

    private P bestGlobalMemoryCell(K[][] board) {
        // HARD/EXPERT only. Caller guarantees.
        P best = null;
        int bestScore = 0;

        for (int r = 0; r < 10; r++) {
            for (int c = 0; c < 10; c++) {
                if (board[r][c] != K.UNKNOWN) continue;
                int mem = GLOBAL_MEMORY_HEAT[r][c];
                if (mem > bestScore) {
                    bestScore = mem;
                    best = new P(r, c);
                }
            }
        }
        return (bestScore >= 2) ? best : null;
    }

    private P pickSearchTieBreaker(List<P> bestCells) {
        int bestDiag = Integer.MAX_VALUE;
        int bestCenter = Integer.MAX_VALUE;
        ArrayList<P> filtered = new ArrayList<>();

        for (P p : bestCells) {
            int diag = Math.min(Math.abs(p.r - p.c), Math.abs((p.r + p.c) - 9));
            int center = Math.abs(p.r - 4) + Math.abs(p.c - 4);

            if (diag < bestDiag || (diag == bestDiag && center < bestCenter)) {
                bestDiag = diag;
                bestCenter = center;
                filtered.clear();
                filtered.add(p);
            } else if (diag == bestDiag && center == bestCenter) {
                filtered.add(p);
            }
        }
        return filtered.get(rng.nextInt(filtered.size()));
    }

    private P pickTargetEndCell(K[][] board, int[][] heat, List<P> hitCluster, List<P> candidates) {
        if (hitCluster == null || hitCluster.isEmpty()) return null;

        boolean sameRow = true, sameCol = true;
        int r0 = hitCluster.get(0).r;
        int c0 = hitCluster.get(0).c;
        for (P p : hitCluster) {
            if (p.r != r0) sameRow = false;
            if (p.c != c0) sameCol = false;
        }

        HashSet<Long> preferred = new HashSet<>();
        if (hitCluster.size() == 1) {
            P p = hitCluster.get(0);
            addIfUnknown(preferred, board, p.r - 1, p.c);
            addIfUnknown(preferred, board, p.r + 1, p.c);
            addIfUnknown(preferred, board, p.r, p.c - 1);
            addIfUnknown(preferred, board, p.r, p.c + 1);
        } else if (sameRow) {
            int r = r0;
            int minC = 10, maxC = -1;
            for (P p : hitCluster) { minC = Math.min(minC, p.c); maxC = Math.max(maxC, p.c); }
            addIfUnknown(preferred, board, r, minC - 1);
            addIfUnknown(preferred, board, r, maxC + 1);
        } else if (sameCol) {
            int c = c0;
            int minR = 10, maxR = -1;
            for (P p : hitCluster) { minR = Math.min(minR, p.r); maxR = Math.max(maxR, p.r); }
            addIfUnknown(preferred, board, minR - 1, c);
            addIfUnknown(preferred, board, maxR + 1, c);
        }

        P best = null;
        int bestScore = -1;
        for (P p : candidates) {
            if (!preferred.contains(key(p.r, p.c))) continue;
            int s = heat[p.r][p.c];
            if (s > bestScore) {
                bestScore = s;
                best = p;
            }
        }
        return best;
    }

    private void addIfUnknown(Set<Long> set, K[][] b, int r, int c) {
        if (r < 0 || r >= 10 || c < 0 || c >= 10) return;
        if (b[r][c] == K.UNKNOWN) set.add(key(r, c));
    }

    // ----------------- Heatmap building -----------------

    private int[][] buildHeatMap(K[][] board, List<Integer> ships, List<P> hitCluster) {
        int[][] heat = new int[10][10];
        boolean targetMode = hitCluster != null && !hitCluster.isEmpty();

        boolean[][] must = new boolean[10][10];
        int mustCount = 0;
        if (targetMode) {
            for (P p : hitCluster) {
                must[p.r][p.c] = true;
                mustCount++;
            }
        }

        boolean weightByLength = (difficulty == Difficulty.HARD || difficulty == Difficulty.EXPERT);

        for (int L : ships) {
            int add = weightByLength ? L : 1;

            // Horizontal
            for (int r = 0; r < 10; r++) {
                for (int c = 0; c <= 10 - L; c++) {
                    if (!segmentValid(board, r, c, 0, 1, L, must, mustCount, targetMode)) continue;
                    for (int i = 0; i < L; i++) heat[r][c + i] += add;
                }
            }
            // Vertical
            for (int r = 0; r <= 10 - L; r++) {
                for (int c = 0; c < 10; c++) {
                    if (!segmentValid(board, r, c, 1, 0, L, must, mustCount, targetMode)) continue;
                    for (int i = 0; i < L; i++) heat[r + i][c] += add;
                }
            }
        }

        // Target helper: around hits
        if (targetMode) {
            int[] dr = {-1, 1, 0, 0};
            int[] dc = {0, 0, -1, 1};
            for (P p : hitCluster) {
                for (int i = 0; i < 4; i++) {
                    int nr = p.r + dr[i], nc = p.c + dc[i];
                    if (nr < 0 || nr >= 10 || nc < 0 || nc >= 10) continue;
                    if (board[nr][nc] == K.UNKNOWN) heat[nr][nc] += 3;
                }
            }
        }

        // SEARCH biases: memory + edges
        if (!targetMode) {
            // Global memory bias: HARD/EXPERT only
            if (difficulty == Difficulty.HARD || difficulty == Difficulty.EXPERT) {
                int globalMemoryWeight = (difficulty == Difficulty.EXPERT) ? 4 : 3;
                for (int r = 0; r < 10; r++) {
                    for (int c = 0; c < 10; c++) {
                        if (board[r][c] != K.UNKNOWN) continue;
                        int mem = GLOBAL_MEMORY_HEAT[r][c];
                        if (mem > 0) {
                            int capped = (mem >= 8) ? 8 : mem;
                            heat[r][c] += globalMemoryWeight * capped;
                        }
                    }
                }
            }

            // Always-on edge preference (stronger to reduce "center-only" vulnerability)
            int edgeAlwaysBase;
            switch (difficulty) {
                case EASY:   edgeAlwaysBase = 0; break;
                case MEDIUM: edgeAlwaysBase = 1; break;
                case HARD:   edgeAlwaysBase = 2; break;
                case EXPERT: edgeAlwaysBase = 2; break;
                default:     edgeAlwaysBase = 1; break;
            }

            if (edgeAlwaysBase > 0) {
                for (int r = 0; r < 10; r++) {
                    for (int c = 0; c < 10; c++) {
                        if (board[r][c] != K.UNKNOWN) continue;
                        int d = borderDist(r, c);
                        int ring = Math.max(0, 2 - d); // edges & near-edges
                        if (ring > 0) heat[r][c] += edgeAlwaysBase * ring;
                    }
                }
            }

            // Cold-streak edge shift (earlier and stronger)
            int threshold;
            switch (difficulty) {
                case EASY:   threshold = 10; break;
                case MEDIUM: threshold = 6;  break;
                case HARD:   threshold = 5;  break;
                case EXPERT: threshold = 4;  break;
                default:     threshold = 6;  break;
            }

            int unknown = countUnknown(board);
            boolean lateGame = unknown <= 26;

            if (lateGame || missesSinceLastHit >= threshold) {
                float t = lateGame ? 1.0f : clamp01((missesSinceLastHit - threshold) / 10f);

                for (int r = 0; r < 10; r++) {
                    for (int c = 0; c < 10; c++) {
                        if (board[r][c] != K.UNKNOWN) continue;

                        int d = borderDist(r, c);
                        int ring = Math.max(0, 3 - d); // stronger on edges
                        if (ring > 0) {
                            int edgeBase;
                            switch (difficulty) {
                                case EASY:   edgeBase = 1; break;
                                case MEDIUM: edgeBase = 3; break;
                                case HARD:   edgeBase = 4; break;
                                case EXPERT: edgeBase = 5; break;
                                default:     edgeBase = 3; break;
                            }
                            heat[r][c] += Math.round(edgeBase * ring * t);
                        }
                    }
                }
            }
        }

        return heat;
    }

    private boolean segmentValid(K[][] b, int r0, int c0, int dr, int dc, int L,
                                 boolean[][] must, int mustCount, boolean targetMode) {
        int covered = 0;

        for (int i = 0; i < L; i++) {
            int r = r0 + dr * i;
            int c = c0 + dc * i;
            K k = b[r][c];

            if (k == K.MISS) return false;
            if (k == K.SUNK) return false;

            if (targetMode && must[r][c]) covered++;
        }

        return !targetMode || covered == mustCount;
    }

    // ----------------- Sunk ship processing & memory -----------------

    private void processSunkShips(K[][] board, boolean[][] inferredWater) {
        boolean[][] vis = new boolean[10][10];
        int[] dr = {-1, 1, 0, 0};
        int[] dc = {0, 0, -1, 1};

        for (int r = 0; r < 10; r++) {
            for (int c = 0; c < 10; c++) {
                if (board[r][c] != K.SUNK || vis[r][c]) continue;

                ArrayDeque<P> q = new ArrayDeque<>();
                ArrayList<P> cluster = new ArrayList<>();
                q.add(new P(r, c));
                vis[r][c] = true;

                while (!q.isEmpty()) {
                    P p = q.poll();
                    cluster.add(p);

                    for (int i = 0; i < 4; i++) {
                        int nr = p.r + dr[i], nc = p.c + dc[i];
                        if (nr < 0 || nr >= 10 || nc < 0 || nc >= 10) continue;
                        if (vis[nr][nc]) continue;
                        if (board[nr][nc] == K.SUNK) {
                            vis[nr][nc] = true;
                            q.add(new P(nr, nc));
                        }
                    }
                }

                String sig = clusterSignature(cluster);
                if (processedSunkClusters.contains(sig)) continue;
                processedSunkClusters.add(sig);

                // Remove ship length from remaining
                removeShipLen(cluster.size());

                // Update GLOBAL memory only on HARD/EXPERT
                if (difficulty == Difficulty.HARD || difficulty == Difficulty.EXPERT) {
                    for (P p : cluster) rememberGlobalCell(p.r, p.c);
                }

                // Infer water around sunk ship for "no touching" rules
                if (enforceNoAdjacentRule) markNeighborsAsWater(cluster, inferredWater);
            }
        }
    }

    private void removeShipLen(int len) {
        for (int i = 0; i < remainingShips.size(); i++) {
            if (remainingShips.get(i) == len) {
                remainingShips.remove(i);
                return;
            }
        }
    }

    private void markNeighborsAsWater(List<P> cluster, boolean[][] inferredWater) {
        for (P p : cluster) {
            for (int rr = p.r - 1; rr <= p.r + 1; rr++) {
                for (int cc = p.c - 1; cc <= p.c + 1; cc++) {
                    if (rr < 0 || rr >= 10 || cc < 0 || cc >= 10) continue;
                    inferredWater[rr][cc] = true;
                }
            }
        }
    }

    private String clusterSignature(List<P> cluster) {
        cluster.sort((a, b) -> (a.r != b.r) ? Integer.compare(a.r, b.r) : Integer.compare(a.c, b.c));
        StringBuilder sb = new StringBuilder(cluster.size() * 6);
        for (P p : cluster) sb.append(p.r).append(',').append(p.c).append(';');
        return sb.toString();
    }

    // ----------------- Hit clusters (Target mode) -----------------

    private List<P> findLargestHitCluster(K[][] board) {
        boolean[][] vis = new boolean[10][10];
        int[] dr = {-1, 1, 0, 0};
        int[] dc = {0, 0, -1, 1};

        ArrayList<P> best = new ArrayList<>();

        for (int r = 0; r < 10; r++) {
            for (int c = 0; c < 10; c++) {
                if (board[r][c] != K.HIT || vis[r][c]) continue;

                ArrayDeque<P> q = new ArrayDeque<>();
                ArrayList<P> cur = new ArrayList<>();
                q.add(new P(r, c));
                vis[r][c] = true;

                while (!q.isEmpty()) {
                    P p = q.poll();
                    cur.add(p);

                    for (int i = 0; i < 4; i++) {
                        int nr = p.r + dr[i], nc = p.c + dc[i];
                        if (nr < 0 || nr >= 10 || nc < 0 || nc >= 10) continue;
                        if (vis[nr][nc]) continue;
                        if (board[nr][nc] == K.HIT) {
                            vis[nr][nc] = true;
                            q.add(new P(nr, nc));
                        }
                    }
                }

                if (cur.size() > best.size()) best = cur;
            }
        }
        return best;
    }

    // ----------------- Board conversion & coordinate helpers -----------------

    private K[][] toKnown(Cell[][] m) {
        K[][] k = new K[10][10];
        if (m == null || m.length != 10) return k;

        for (int r = 0; r < 10; r++) {
            for (int c = 0; c < 10; c++) {
                byte t = m[r][c].getTip();
                if (t == CELL_TYPE.OPEN_FREE) k[r][c] = K.MISS;
                else if (t == CELL_TYPE.OPEN_WOUND) k[r][c] = K.HIT;
                else if (t == CELL_TYPE.OPEN_DEATH) k[r][c] = K.SUNK;
                else k[r][c] = K.UNKNOWN;
            }
        }
        return k;
    }

    private Coordinates randomReasonable(K[][] board, List<Integer> ships) {
        int maxLen = 1;
        for (int L : ships) maxLen = Math.max(maxLen, L);
        boolean useParity = maxLen > 1;

        ArrayList<P> candidates = new ArrayList<>();
        for (int r = 0; r < 10; r++) {
            for (int c = 0; c < 10; c++) {
                if (board[r][c] != K.UNKNOWN) continue;
                if (useParity && (((r + c) & 1) != 0)) continue;
                candidates.add(new P(r, c));
            }
        }

        if (candidates.isEmpty()) {
            for (int r = 0; r < 10; r++) for (int c = 0; c < 10; c++) {
                if (board[r][c] == K.UNKNOWN) candidates.add(new P(r, c));
            }
        }

        if (candidates.isEmpty()) return null;
        P p = candidates.get(rng.nextInt(candidates.size()));
        return coordRC(p.r, p.c);
    }

    private Coordinates coordRC(int row, int col) {
        Coordinates c = new Coordinates();
        c.setX((byte) row);
        c.setY((byte) col);
        return c;
    }

    private float clamp01(float v) {
        if (v < 0f) return 0f;
        if (v > 1f) return 1f;
        return v;
    }

    private int borderDist(int r, int c) {
        int d1 = Math.min(r, 9 - r);
        int d2 = Math.min(c, 9 - c);
        return Math.min(d1, d2);
    }

    private int countUnknown(K[][] board) {
        int n = 0;
        for (int r = 0; r < 10; r++) for (int c = 0; c < 10; c++) {
            if (board[r][c] == K.UNKNOWN) n++;
        }
        return n;
    }

    private long key(int r, int c) { return (((long) r) << 32) | (c & 0xffffffffL); }

    // ----------------- Anti-freeze helpers -----------------

    private boolean isUnopened(Cell[][] field, int r, int c) {
        if (field == null || field.length != 10) return false;
        if (r < 0 || r >= 10 || c < 0 || c >= 10) return false;
        byte tip = field[r][c].getTip();
        return tip != CELL_TYPE.OPEN_FREE && tip != CELL_TYPE.OPEN_WOUND && tip != CELL_TYPE.OPEN_DEATH;
    }

    private boolean hasAnyUnopened(Cell[][] field) {
        if (field == null || field.length != 10) return false;
        for (int r = 0; r < 10; r++) for (int c = 0; c < 10; c++) {
            if (isUnopened(field, r, c)) return true;
        }
        return false;
    }

    private Coordinates findAnyUnopened(Cell[][] field) {
        if (field == null || field.length != 10) return null;
        ArrayList<P> list = new ArrayList<>();
        for (int r = 0; r < 10; r++) for (int c = 0; c < 10; c++) {
            if (isUnopened(field, r, c)) list.add(new P(r, c));
        }
        if (list.isEmpty()) return null;
        P p = list.get(rng.nextInt(list.size()));
        return coordRC(p.r, p.c);
    }

    // ----------------- Small struct -----------------

    private static final class P {
        final int r, c;
        P(int r, int c) { this.r = r; this.c = c; }
    }
}
