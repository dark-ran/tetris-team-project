package tetris.rule;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import tetris.board.Board;
import tetris.piece.Tetromino;

/** 시계방향 SRS 보정. 행은 아래쪽이 양수이며, 호출 측에서 아이템의 회전 허용 여부를 검사한다. */
public final class SrsRotation {
    public record Placement(Tetromino piece, int row, int column) { }
    private record Offset(int row, int column) { }

    // 0->R, R->2, 2->L, L->0. 기본 위치를 먼저 검사하고 표에 정해진 순서만 시도한다.
    private static final List<List<Offset>> NORMAL = List.of(
            offsets(0, 0, 0, -1, -1, -1, 2, 0, 2, -1),
            offsets(0, 0, 0, 1, 1, 1, -2, 0, -2, 1),
            offsets(0, 0, 0, 1, -1, 1, 2, 0, 2, 1),
            offsets(0, 0, 0, -1, 1, -1, -2, 0, -2, -1));
    private static final List<List<Offset>> STRAIGHT = List.of(
            offsets(0, 0, 0, -2, 0, 1, 1, -2, -2, 1),
            offsets(0, 0, 0, -1, 0, 2, -2, -1, 1, 2),
            offsets(0, 0, 0, 2, 0, -1, -1, 2, 2, -1),
            offsets(0, 0, 0, 1, 0, -2, 2, 1, -1, -2));
    private static final List<Offset> IN_PLACE = List.of(new Offset(0, 0));

    private SrsRotation() { }

    /** 보드와 원본 블록을 바꾸지 않고 회전 가능한 첫 위치를 반환한다. 전부 막히면 빈 값이다. */
    public static Optional<Placement> clockwise(Board board, Tetromino piece, int row, int column) {
        Objects.requireNonNull(board);
        Objects.requireNonNull(piece);
        Tetromino rotated = piece.rotateClockwise();
        if (rotated.hasSameLayout(piece)) return Optional.empty();

        // 보이는 20행을 유지한다. 첫 행에서 생성된 I도 위로 잘리지 않게 먼저 보드 안으로 맞춘다.
        int firstRow = Integer.MAX_VALUE;
        for (int[] cell : rotated.cells()) firstRow = Math.min(firstRow, cell[0]);
        int originRow = Math.max(row, -firstRow);
        List<Offset> candidates = switch (piece.type()) {
            case I -> STRAIGHT.get(piece.rotationState());
            case O, SINGLE -> IN_PLACE;
            default -> NORMAL.get(piece.rotationState());
        };
        for (Offset offset : candidates) {
            int nextRow = originRow + offset.row();
            int nextColumn = column + offset.column();
            if (board.canPlace(rotated, nextRow, nextColumn)) {
                return Optional.of(new Placement(rotated, nextRow, nextColumn));
            }
        }
        return Optional.empty();
    }

    private static List<Offset> offsets(int r0, int c0, int r1, int c1, int r2, int c2,
            int r3, int c3, int r4, int c4) {
        return List.of(new Offset(r0, c0), new Offset(r1, c1), new Offset(r2, c2),
                new Offset(r3, c3), new Offset(r4, c4));
    }
}
