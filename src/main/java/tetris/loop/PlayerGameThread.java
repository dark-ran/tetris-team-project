package tetris.loop;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;

import tetris.game.GameAction;
import tetris.game.PlayerSession;

/**
 * 대전 모드에서 플레이어 한 명의 게임 진행을 담당한다.
 * 플레이어마다 독립적인 스레드를 사용한다.
 */
public final class PlayerGameThread {

    private final PlayerSession session;
    private final Runnable updateListener;

    private final BlockingQueue<GameAction> inputQueue =
            new LinkedBlockingQueue<>();

    /** 누르고 있는 키와 그 키가 다음에 반복될 시각(nanoTime). */
    private final Map<GameAction, Long> pressedKeys =
            new ConcurrentHashMap<>();

    private volatile boolean running;
    private volatile boolean paused;

    private Thread worker;

    /** 키를 누른 뒤 반복 이동이 시작되기까지의 시간. 짧게 누르면 한 칸만 움직인다. */
    static final long REPEAT_DELAY = 170;
    /** 반복 이동 간격. */
    static final long REPEAT_INTERVAL = 100;

    public PlayerGameThread(
            PlayerSession session,
            Runnable updateListener) {

        this.session = Objects.requireNonNull(session);
        this.updateListener =
                Objects.requireNonNull(updateListener);
    }

    // 게임 스레드 시작
    public synchronized void start() {

        if (worker != null && worker.isAlive()) return;

        running = true;
        paused = false;

        inputQueue.clear();
        pressedKeys.clear();

        worker = new Thread(
                this::runLoop, "PlayerGameThread");

        worker.setDaemon(true);
        worker.start();
    }

    // 게임 스레드 정지
    public synchronized void stop() {

        running = false;
        paused = false;

        inputQueue.clear();
        pressedKeys.clear();

        if (worker != null) {
            worker.interrupt();
        }
    }

    // 일시정지
    public void pause() {
        paused = true;
        inputQueue.clear();
        pressedKeys.clear();
    }

    // 게임 재개
    public void resume() {
        paused = false;
    }

    public boolean isRunning() {
        return running;
    }

    public boolean isPaused() {
        return paused;
    }

    // 입력 행동을 큐에 추가
    public void submit(GameAction action) {

        Objects.requireNonNull(action);

        if (running && !paused) {
            inputQueue.offer(action);
        }
    }

    // 키를 눌렀을 때
    public void press(GameAction action) {

        if (!running || paused) return;

        long firstRepeat = System.nanoTime()
                + TimeUnit.MILLISECONDS.toNanos(REPEAT_DELAY);
        if (pressedKeys.putIfAbsent(action, firstRepeat) == null) {
            submit(action);
        }
    }

    // 키를 뗐을 때
    public void release(GameAction action) {
        pressedKeys.remove(action);
    }

    // 눌린 키 상태 초기화
    public void clearPressedKeys() {
        pressedKeys.clear();
    }

    // 플레이어별 게임 루프
    private void runLoop() {

        long lastGravity = System.nanoTime();

        try {

            while (running && !session.isGameOver()) {

                if (paused) {

                    Thread.sleep(20);

                    lastGravity = System.nanoTime();

                    continue;
                }

                GameAction action =
                        inputQueue.poll(
                                10, TimeUnit.MILLISECONDS);

                boolean changed = false;

                if (action != null && running && !paused) {

                    session.apply(action);
                    changed = true;
                }

                if (!running || paused) continue;

                long now = System.nanoTime();

                // 키를 누르고 있는 동안 반복 이동. 키마다 누른 시각을 기준으로 센다.
                for (Map.Entry<GameAction, Long> key : pressedKeys.entrySet()) {

                    if (!running || paused || session.isGameOver()) {
                        break;
                    }

                    GameAction held = key.getKey();
                    if (held != GameAction.LEFT
                            && held != GameAction.RIGHT
                            && held != GameAction.DOWN) {
                        continue;
                    }

                    if (now - key.getValue() >= 0) {
                        session.apply(held);
                        changed = true;
                        pressedKeys.replace(held, key.getValue(),
                                now + TimeUnit.MILLISECONDS.toNanos(REPEAT_INTERVAL));
                    }
                }

                // 현재 레벨에 따른 자동 낙하
                if (!session.isGameOver()
                        && TimeUnit.NANOSECONDS.toMillis(
                                now - lastGravity)
                        >= session.gravityIntervalMillis()) {

                    session.apply(GameAction.TICK);

                    lastGravity = now;
                    changed = true;
                }

                // 화면 갱신은 Swing EDT에서 실행
                if (changed && running) {
                    SwingUtilities.invokeLater(updateListener);
                }
            }

        } catch (InterruptedException e) {

            Thread.currentThread().interrupt();

        } finally {

            running = false;
            inputQueue.clear();
            pressedKeys.clear();

            SwingUtilities.invokeLater(updateListener);
        }
    }
}