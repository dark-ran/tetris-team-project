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
 * <p>사람처럼 0.5~1초 간격으로 호출하는 것을 전제로 한다. 호출 간격은 사용하는 쪽에서 정한다.</p>
 */
public final class ComputerPlayer {
    // 높이 합, 지운 줄, 구멍, 울퉁불퉁함 가중치. 널리 쓰이는 4특징 평가식의 값을 사용한다.
    private static final double HEIGHT_WEIGHT = -0.510066;
    private static final double LINES_WEIGHT = 0.760666;
    private static final double HOLES_WEIGHT = -0.35663;
    private static final double BUMPINESS_WEIGHT = -0.184483;

    private GameAction lastAction;
    private String lastShape;
    private int lastLeft;
    private int lastBoardHash;
    private boolean rotationBlocked;

    /** 다음에 누를 행동. 움직일 블록이 없거나 게임이 끝났으면 null이다. */
    public GameAction nextAction(PlayerSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "보드 상태가 필요합니다.");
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

        Placement target = bestPlacement(board, shape, rotatable(piece) && !rotationBlocked, top);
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

    /** 놓을 수 있는 자리 중 점수가 가장 높은 곳. 같은 점수면 모양 이름과 열 순서로 정한다. */
    static Placement bestPlacement(int[][] board, int[][] shape, boolean rotate, int startRow) {
        List<int[][]> shapes = new ArrayList<>();
        int[][] current = shape;
        int turns = rotate ? 4 : 1;
        for (int turn = 0; turn < turns; turn++) {
            int[][] candidate = current;
            if (shapes.stream().noneMatch(seen -> key(seen).equals(key(candidate)))) shapes.add(candidate);
            current = normalize(rotate(current));
        }
        shapes.sort(Comparator.comparing(ComputerPlayer::key));

        Placement best = null;
        for (int[][] candidate : shapes) {
            int width = Arrays.stream(candidate).mapToInt(cell -> cell[1]).max().orElse(0) + 1;
            for (int left = 0; left + width <= Board.COLUMNS; left++) {
                int row = dropRow(board, candidate, left, Math.max(0, startRow));
                if (row < 0) continue;
                double score = evaluate(place(board, candidate, row, left));
                if (best == null || score > best.score()) {
                    best = new Placement(key(candidate), left, score);
                }
            }
        }
        return best;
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
