package tetris.game;

import static org.junit.jupiter.api.Assertions.*;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tetris.piece.ItemType;
import tetris.piece.PieceQueue;
import tetris.piece.PieceType;
import tetris.piece.Tetromino;

class RotationItemCompatibilityTest {
    @ParameterizedTest
    @MethodSource("markedPieces")
    void floorKicksPreserveItemMarksAndLockEffects(Tetromino piece) {
        PlayerSession session = new PlayerSession(engine(piece));
        session.start(BattleMode.ITEM, Difficulty.NORMAL);
        for (int i = 0; i < 18; i++) session.apply(GameAction.DOWN);
        assertTrue(session.apply(GameAction.ROTATE_CLOCKWISE).changed());
        PlayerSnapshot rotated = session.snapshot();
        assertEquals(17, rotated.currentPiece().row());
        assertEquals(2, rotated.currentPiece().column());
        assertEquals(piece.itemType(), rotated.currentPiece().itemType());
        assertEquals(piece.itemType() == ItemType.GOLDEN ? 4 : 1, markedCells(rotated.currentPiece()));
        long before = session.score();
        GameActionResult locked = session.apply(GameAction.HARD_DROP);
        assertEquals(before + (piece.itemType() == ItemType.LINE_CLEAR ? 100 : 0), session.score());
        assertEquals(piece.itemType() == ItemType.LINE_CLEAR ? 1 : 0, locked.clearedRows());
        assertTrue(locked.attackLines().isEmpty());
        PlayerSnapshot after = session.snapshot();
        int remainingMarks = 0;
        for (int row = 0; row < 20; row++) for (int column = 0; column < 10; column++) {
            if (after.itemAt(row, column) == piece.itemType()) remainingMarks++;
        }
        assertEquals(piece.itemType() == ItemType.GOLDEN ? 4 : 0, remainingMarks);
    }

    static Stream<Arguments> markedPieces() {
        return Stream.of(Arguments.of(new Tetromino(PieceType.T).withItem(ItemType.LINE_CLEAR, 0)),
                Arguments.of(new Tetromino(PieceType.T).withItem(ItemType.GOLDEN)));
    }

    @Test
    void weightBombAndSingleCellKeepTheirOwnMovementAndLockRules() {
        for (Tetromino piece : new Tetromino[] {Tetromino.weight(), Tetromino.bomb(), Tetromino.singleCell()}) {
            GameEngine engine = engine(piece);
            engine.newGame(GameMode.ITEM);
            Tetromino before = engine.state().currentPiece();
            assertFalse(engine.apply(GameAction.ROTATE_CLOCKWISE).changed());
            assertSame(before, engine.state().currentPiece());
            assertTrue(engine.apply(GameAction.HARD_DROP).pieceLocked());
            int cells = 0;
            for (int[] row : engine.state().board().snapshot()) for (int value : row) {
                if (value != 0) cells++;
            }
            assertEquals(piece.itemType() == ItemType.WEIGHT ? 6 : piece.itemType() == ItemType.BOMB ? 0 : 1,
                    cells);
        }
    }

    private static int markedCells(PlayerSnapshot.PieceView piece) {
        int count = 0;
        for (boolean mark : piece.itemCells()) if (mark) count++;
        return count;
    }

    private static GameEngine engine(Tetromino piece) {
        return new GameEngine(() -> PieceQueue.generatedBy(() -> piece, 1), new CenteredPieceSpawnPolicy());
    }
}
