package tetris.game;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import tetris.piece.PieceQueue;
import tetris.piece.PieceType;
import tetris.piece.Tetromino;

/** 바닥의 6칸을 먼저 채우고 W가 나머지 4칸을 완성하는 고정 순서. */
public final class WeightCompletionSupport {
    private WeightCompletionSupport() { }

    public static GameEngine engine(int completedRows, boolean obstacle) {
        int singles = columns(completedRows, obstacle).size();
        return new GameEngine(() -> {
            AtomicInteger index = new AtomicInteger();
            return PieceQueue.generatedBy(() -> {
                int next = index.getAndIncrement();
                return next < singles ? Tetromino.singleCell()
                        : next == singles ? Tetromino.weight() : new Tetromino(PieceType.I);
            }, 1);
        }, new CenteredPieceSpawnPolicy());
    }

    public static List<Integer> columns(int completedRows, boolean obstacle) {
        List<Integer> columns = new ArrayList<>();
        for (int row = 0; row < completedRows; row++) {
            for (int column = 0; column < 10; column++) columns.add(column);
        }
        columns.addAll(List.of(0, 1, 2, 7, 8, 9));
        if (obstacle) columns.add(4);
        return List.copyOf(columns);
    }

    public static void prepare(GameEngine engine, int completedRows, boolean obstacle) {
        for (int column : columns(completedRows, obstacle)) {
            while (engine.state().currentColumn() != column) {
                if (!engine.apply(engine.state().currentColumn() < column
                        ? GameAction.RIGHT : GameAction.LEFT).changed()) {
                    throw new AssertionError("Fixture cannot reach column " + column);
                }
            }
            engine.apply(GameAction.HARD_DROP);
        }
    }
}
