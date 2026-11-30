package tetris.game;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 여러 명(2~4명)이 함께하는 P2P 대전의 공격 대상·승패·순위 규칙. 상태를 갖지 않는 계산만 제공한다.
 *
 * <ul>
 *   <li>공격 줄은 공격한 플레이어 다음 순서에서 아직 남아 있는 첫 플레이어에게 간다.</li>
 *   <li>한 명만 남으면 그 플레이어가 이긴다. 남은 플레이어가 동시에 모두 끝나면 무승부다.</li>
 *   <li>시간제한 모드에서 시간이 다 되면 남아 있는 플레이어 중 점수가 가장 높은 쪽이 이긴다. 같으면 무승부다.</li>
 *   <li>순위는 남은 플레이어(점수 높은 순) 뒤에 늦게 탈락한 순서로 매긴다.</li>
 * </ul>
 */
public final class MultiBattleRules {
    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 4;
    /** 무승부일 때의 승자 번호. */
    public static final int DRAW = -1;

    private MultiBattleRules() { }

    /** 판정 결과. finished가 false이면 아직 진행 중이고 winner는 의미가 없다. */
    public record Outcome(boolean finished, int winner) {
        public static final Outcome ONGOING = new Outcome(false, DRAW);

        public boolean isDraw() {
            return finished && winner == DRAW;
        }
    }

    /** 공격 줄을 받을 플레이어. 받을 사람이 없으면 -1이다. */
    public static int attackTarget(int attacker, boolean[] out) {
        Objects.requireNonNull(out);
        Objects.checkIndex(attacker, out.length);
        for (int step = 1; step < out.length; step++) {
            int candidate = (attacker + step) % out.length;
            if (!out[candidate]) return candidate;
        }
        return -1;
    }

    public static Outcome decide(boolean[] out, long[] scores, boolean timeUp) {
        Objects.requireNonNull(out);
        Objects.requireNonNull(scores);
        if (out.length != scores.length) throw new IllegalArgumentException("플레이어 수가 맞지 않습니다.");
        List<Integer> alive = alive(out);
        if (alive.isEmpty()) return new Outcome(true, DRAW);
        if (alive.size() == 1) return new Outcome(true, alive.getFirst());
        if (!timeUp) return Outcome.ONGOING;
        long best = alive.stream().mapToLong(index -> scores[index]).max().orElseThrow();
        List<Integer> leaders = alive.stream().filter(index -> scores[index] == best).toList();
        return new Outcome(true, leaders.size() == 1 ? leaders.getFirst() : DRAW);
    }

    /**
     * 최종 순위. 남은 플레이어를 점수 높은 순(같으면 번호 순)으로 먼저 두고,
     * 탈락한 플레이어는 늦게 탈락한 순서로 뒤에 둔다.
     *
     * @param eliminated 탈락한 순서대로의 플레이어 번호
     */
    public static List<Integer> ranking(boolean[] out, long[] scores, List<Integer> eliminated) {
        Objects.requireNonNull(eliminated);
        List<Integer> order = new ArrayList<>(alive(out));
        order.sort(Comparator.<Integer>comparingLong(index -> -scores[index]).thenComparingInt(index -> index));
        for (int i = eliminated.size() - 1; i >= 0; i--) {
            int index = eliminated.get(i);
            if (!order.contains(index)) order.add(index);
        }
        for (int index = 0; index < out.length; index++) {
            if (!order.contains(index)) order.add(index);
        }
        return order;
    }

    private static List<Integer> alive(boolean[] out) {
        List<Integer> alive = new ArrayList<>();
        for (int index = 0; index < out.length; index++) {
            if (!out[index]) alive.add(index);
        }
        return alive;
    }
}
