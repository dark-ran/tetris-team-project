package tetris.ai;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import tetris.board.Board;
import tetris.game.GameAction;
import tetris.piece.ItemType;
import tetris.game.PlayerSnapshot;
import tetris.game.PlayerSnapshot.PieceView;

/**
 * 컴퓨터 대전 상대. 현재 보드 상태를 받아 다음에 누를 키(행동) 하나를 돌려준다.
 *
 * <p>호출할 때마다 현재 블록이 갈 수 있는 회전·열 조합을 모두 놓아 보고, 높이·구멍·울퉁불퉁함·지운 줄 수로
 * 점수를 매겨 가장 좋은 자리를 고른다. 그 자리와 모양이 같아질 때까지 회전하고, 열을 맞춘 뒤 바로 내린다.
 * 같은 보드에서는 같은 자리를 고르므로, 한 번에 한 키씩 눌러도 목표가 흔들리지 않는다.</p>
 *
 * <p>사람처럼 0.5~1초 간격으로 호출하는 것을 전제로 한다(요구사항 12쪽). 키 간격과 현재 낙하 간격을 알면,
 * 필요한 키를 다 누르는 동안 블록이 얼마나 떨어질지 계산해 도중에 걸려 굳어 버리는 자리는 고르지 않는다.</p>
 *
 * <p>키를 많이 눌러야 하는 자리를 감점하는 방식도 시험했지만, 가까운 자리만 고르느라 쌓는 모양이 나빠져
 * 오래 버티지 못했다. 낙하가 최고 속도(0.1초)가 되면 0.5~1초에 한 번 누르는 키로는 양쪽 끝 열에 갈 수 없으므로,
 * 컴퓨터가 오래 버티지 못하는 것은 이 호출 간격에서 생기는 한계다.</p>
 */
public final class ComputerPlayer {
    // 높이 합, 지운 줄, 구멍, 울퉁불퉁함 가중치. 널리 쓰이는 4특징 평가식의 값을 사용한다.
    private static final double HEIGHT_WEIGHT = -0.510066;
    private static final double LINES_WEIGHT = 0.760666;
    private static final double HOLES_WEIGHT = -0.35663;
    private static final double BUMPINESS_WEIGHT = -0.184483;
    /** 낙하 간격을 모를 때. 시간 압박이 없는 것으로 본다. */
    static final long NO_GRAVITY = Long.MAX_VALUE;

    private final long keyDelayMillis;
    private GameAction lastAction;
    private String lastShape;
    private int lastLeft;
    private int lastBoardHash;
    private boolean rotationBlocked;

    /** 시간 압박을 고려하지 않는 컴퓨터. */
    public ComputerPlayer() {
        this(0);
    }

    /** @param keyDelayMillis 이 컴퓨터를 호출하는(키를 누르는) 간격 */
    public ComputerPlayer(long keyDelayMillis) {
        if (keyDelayMillis < 0) throw new IllegalArgumentException("키 간격은 0 이상이어야 합니다.");
        this.keyDelayMillis = keyDelayMillis;
    }

    /** 다음에 누를 행동. 낙하 간격을 모를 때 쓴다. */
    public GameAction nextAction(PlayerSnapshot snapshot) {
        return nextAction(snapshot, NO_GRAVITY);
    }

    /**
     * 다음에 누를 행동. 움직일 블록이 없거나 게임이 끝났으면 null이다.
     *
     * @param gravityMillis 지금 블록이 한 칸 떨어지는 간격
     */
    public GameAction nextAction(PlayerSnapshot snapshot, long gravityMillis) {
        Objects.requireNonNull(snapshot, "보드 상태가 필요합니다.");
        if (gravityMillis <= 0) throw new IllegalArgumentException("낙하 간격은 0보다 커야 합니다.");
        PieceView piece = snapshot.currentPiece();
        if (snapshot.isGameOver() || piece == null) {
            remember(null, null, 0, 0);
            return null;
        }
        int[][] board = snapshot.boardCells();
        int boardHash = Arrays.deepHashCode(board);
        int[][] shape = normalize(absoluteCells(piece));
        String shapeKey = key(shape);
        int left = leftColumn(piece);
        int top = topRow(piece);

        // 보드가 바뀌었으면(블록이 고정됨) 새 블록으로 보고 막힘 기록을 지운다.
        if (boardHash != lastBoardHash) rotationBlocked = false;
        boolean samePiece = boardHash == lastBoardHash && shapeKey.equals(lastShape);
        if (samePiece && lastAction == GameAction.ROTATE_CLOCKWISE) rotationBlocked = true;
        boolean moveBlocked = samePiece && left == lastLeft
                && (lastAction == GameAction.LEFT || lastAction == GameAction.RIGHT);

        Timing timing = new Timing(keyDelayMillis, gravityMillis);
        Placement target = bestPlacement(board, shape, rotatable(piece) && !rotationBlocked, top, left, timing);
        GameAction action;
        if (target == null || moveBlocked) {
            action = GameAction.HARD_DROP;
        } else if (!target.shapeKey().equals(shapeKey)) {
            action = GameAction.ROTATE_CLOCKWISE;
        } else if (target.left() < left) {
            action = GameAction.LEFT;
        } else if (target.left() > left) {
            action = GameAction.RIGHT;
        } else {
            action = GameAction.HARD_DROP;
        }
        remember(action, shapeKey, left, boardHash);
        return action;
    }

    private void remember(GameAction action, String shape, int left, int boardHash) {
        lastAction = action;
        lastShape = shape;
        lastLeft = left;
        lastBoardHash = boardHash;
    }

    private static boolean rotatable(PieceView piece) {
        return piece.itemType() != ItemType.WEIGHT && piece.itemType() != ItemType.BOMB;
    }

    /** 키 간격과 낙하 간격. 키를 k번째 누를 때까지 블록이 최대 몇 줄 떨어지는지 계산한다. */
    record Timing(long keyDelayMillis, long gravityMillis) {
        static final Timing NONE = new Timing(0, NO_GRAVITY);

        /**
         * 지금부터 keyIndex번째 키를 누르기 전까지 떨어지는 줄 수. 다음 낙하가 언제 올지 모르므로 평균으로 잡는다.
         * 넉넉히(올림) 잡는 방식은 갈 수 있는 자리까지 빼 버려 측정에서 더 나빴다.
         */
        long rowsFallenBefore(int keyIndex) {
            if (gravityMillis == NO_GRAVITY || keyIndex <= 0) return 0;
            return keyDelayMillis * keyIndex / gravityMillis;
        }
    }

    /** 시간 압박 없이 놓을 수 있는 자리 중 점수가 가장 높은 곳. */
    static Placement bestPlacement(int[][] board, int[][] shape, boolean rotate, int startRow) {
        return bestPlacement(board, shape, rotate, startRow, -1, Timing.NONE);
    }

    /**
     * 놓을 자리 중 점수가 가장 높은 곳. 같은 점수면 모양 이름과 열 순서로 정한다.
     * currentLeft가 0 이상이면 지금 위치에서 키를 눌러 가는 동안 블록이 떨어지는 것까지 계산해 갈 수 있는 자리만 고른다.
     * 갈 수 있는 자리가 하나도 없으면 시간을 고려하지 않고 고른다.
     */
    static Placement bestPlacement(int[][] board, int[][] shape, boolean rotate, int startRow,
            int currentLeft, Timing timing) {
        List<int[][]> rotations = rotations(shape, rotate);
        Placement best = null;
        Placement fallback = null;
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < rotations.size(); i++) order.add(i);
        order.sort(Comparator.comparing(i -> key(rotations.get(i))));
        int top = Math.max(0, startRow);

        for (int turns : order) {
            int[][] candidate = rotations.get(turns);
            int width = Arrays.stream(candidate).mapToInt(cell -> cell[1]).max().orElse(0) + 1;
            for (int left = 0; left + width <= Board.COLUMNS; left++) {
                int row = dropRow(board, candidate, left, top);
                if (row < 0) continue;
                double quality = evaluate(place(board, candidate, row, left));
                if (fallback == null || quality > fallback.score()) {
                    fallback = new Placement(key(candidate), left, quality);
                }
                if (currentLeft < 0) continue;
                int pathRow = reachableRow(board, rotations, turns, currentLeft, left, top, timing);
                if (pathRow < 0) continue;
                int landing = dropRow(board, candidate, left, pathRow);
                if (landing < 0) continue;
                double score = evaluate(place(board, candidate, landing, left));
                if (best == null || score > best.score()) best = new Placement(key(candidate), left, score);
            }
        }
        return best != null ? best : fallback;
    }

    /**
     * 회전을 먼저 하고 좌우로 옮기는 순서로 키를 누를 때, 바로 내리기 직전에 블록이 있을 행.
     * 도중에 더 내려갈 수 없어 굳어 버리거나 회전·이동이 막히면 -1이다.
     */
    static int reachableRow(int[][] board, List<int[][]> rotations, int turns, int fromLeft, int toLeft,
            int startRow, Timing timing) {
        int[][] shape = rotations.getFirst();
        int left = fromLeft;
        int row = startRow;
        if (!fits(board, shape, row, left)) return -1;
        int moves = Math.abs(toLeft - fromLeft);
        int step = Integer.signum(toLeft - fromLeft);
        int keys = turns + moves;
        for (int key = 0; key < keys; key++) {
            // 이번 키를 누르기 전까지 떨어진 줄만큼 내린다. 더 내려갈 수 없으면 그 자리에서 굳는다.
            long fall = timing.rowsFallenBefore(key) - timing.rowsFallenBefore(key - 1);
            for (long i = 0; i < fall; i++) {
                if (!fits(board, shape, row + 1, left)) return -1;
                row++;
            }
            if (key < turns) {
                shape = rotations.get(key + 1);
            } else {
                left += step;
            }
            if (!fits(board, shape, row, left)) return -1;
        }
        // 마지막(바로 내리기) 키를 누르기 전까지 떨어지는 동안 굳지 않으면 된다.
        long fall = timing.rowsFallenBefore(keys) - timing.rowsFallenBefore(keys - 1);
        for (long i = 0; i < fall; i++) {
            if (!fits(board, shape, row + 1, left)) return -1;
            row++;
        }
        return row;
    }

    /** 지금 모양부터 시계방향으로 돌린 모양들. 같은 모양이 다시 나오면 멈춘다. */
    private static List<int[][]> rotations(int[][] shape, boolean rotate) {
        List<int[][]> rotations = new ArrayList<>();
        int[][] current = shape;
        for (int turn = 0; turn < (rotate ? 4 : 1); turn++) {
            String currentKey = key(current);
            if (rotations.stream().anyMatch(seen -> key(seen).equals(currentKey))) break;
            rotations.add(current);
            current = normalize(rotate(current));
        }
        return rotations;
    }

    /** 위에서부터 내려 더 내려갈 수 없는 행. 시작 행에도 놓을 수 없으면 -1. */
    static int dropRow(int[][] board, int[][] shape, int left, int startRow) {
        if (!fits(board, shape, startRow, left)) return -1;
        int row = startRow;
        while (fits(board, shape, row + 1, left)) row++;
        return row;
    }

    private static boolean fits(int[][] board, int[][] shape, int row, int left) {
        for (int[] cell : shape) {
            int r = row + cell[0];
            int c = left + cell[1];
            if (r < 0 || r >= Board.ROWS || c < 0 || c >= Board.COLUMNS) return false;
            if (board[r][c] != Board.EMPTY_CELL) return false;
        }
        return true;
    }

    private static int[][] place(int[][] board, int[][] shape, int row, int left) {
        int[][] next = new int[Board.ROWS][];
        for (int r = 0; r < Board.ROWS; r++) next[r] = board[r].clone();
        for (int[] cell : shape) next[row + cell[0]][left + cell[1]] = 1;
        return next;
    }

    /** 놓은 뒤의 보드 점수. 꽉 찬 줄은 지운 것으로 보고 계산한다. */
    static double evaluate(int[][] board) {
        List<int[]> rows = new ArrayList<>();
        int lines = 0;
        for (int[] row : board) {
            if (Arrays.stream(row).allMatch(cell -> cell != Board.EMPTY_CELL)) lines++;
            else rows.add(row);
        }
        int[][] cleared = new int[Board.ROWS][];
        for (int r = 0; r < lines; r++) cleared[r] = new int[Board.COLUMNS];
        for (int r = 0; r < rows.size(); r++) cleared[lines + r] = rows.get(r);

        int[] heights = new int[Board.COLUMNS];
        int holes = 0;
        for (int c = 0; c < Board.COLUMNS; c++) {
            boolean seen = false;
            for (int r = 0; r < Board.ROWS; r++) {
                if (cleared[r][c] != Board.EMPTY_CELL) {
                    if (!seen) heights[c] = Board.ROWS - r;
                    seen = true;
                } else if (seen) {
                    holes++;
                }
            }
        }
        int height = Arrays.stream(heights).sum();
        int bumpiness = 0;
        for (int c = 0; c + 1 < Board.COLUMNS; c++) bumpiness += Math.abs(heights[c] - heights[c + 1]);
        return HEIGHT_WEIGHT * height + LINES_WEIGHT * lines
                + HOLES_WEIGHT * holes + BUMPINESS_WEIGHT * bumpiness;
    }

    private static int[][] absoluteCells(PieceView piece) {
        int[][] cells = piece.cells();
        for (int[] cell : cells) {
            cell[0] += piece.row();
            cell[1] += piece.column();
        }
        return cells;
    }

    private static int leftColumn(PieceView piece) {
        return Arrays.stream(absoluteCells(piece)).mapToInt(cell -> cell[1]).min().orElse(0);
    }

    private static int topRow(PieceView piece) {
        return Arrays.stream(absoluteCells(piece)).mapToInt(cell -> cell[0]).min().orElse(0);
    }

    /** 시계방향 90도. (행, 열) → (열, -행) 후 다시 0부터 시작하도록 맞춘다. */
    private static int[][] rotate(int[][] shape) {
        int[][] rotated = new int[shape.length][];
        for (int i = 0; i < shape.length; i++) rotated[i] = new int[] {shape[i][1], -shape[i][0]};
        return rotated;
    }

    /** 가장 위·왼쪽 칸이 0이 되도록 옮기고 행·열 순서로 정렬한다. */
    static int[][] normalize(int[][] cells) {
        int minRow = Arrays.stream(cells).mapToInt(cell -> cell[0]).min().orElse(0);
        int minColumn = Arrays.stream(cells).mapToInt(cell -> cell[1]).min().orElse(0);
        int[][] normalized = new int[cells.length][];
        for (int i = 0; i < cells.length; i++) {
            normalized[i] = new int[] {cells[i][0] - minRow, cells[i][1] - minColumn};
        }
        Arrays.sort(normalized, Comparator.<int[]>comparingInt(cell -> cell[0]).thenComparingInt(cell -> cell[1]));
        return normalized;
    }

    private static String key(int[][] shape) {
        StringBuilder text = new StringBuilder();
        for (int[] cell : shape) text.append(cell[0]).append(',').append(cell[1]).append(';');
        return text.toString();
    }

    /** 고른 자리: 놓을 모양, 가장 왼쪽 칸의 열, 평가 점수. */
    record Placement(String shapeKey, int left, double score) { }
}
