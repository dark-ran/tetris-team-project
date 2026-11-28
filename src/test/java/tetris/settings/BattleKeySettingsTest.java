package tetris.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.awt.event.KeyEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tetris.game.GameAction;
import tetris.input.KeyMapper;

class BattleKeySettingsTest {
    @TempDir Path directory;

    @Test
    void playerKeysSurviveSavingAndOtherSettingChangesAndMapToTheRightPlayer() {
        SettingsRepository repository = new SettingsRepository(directory.resolve("settings"));
        SettingsService settings = new SettingsService(repository);
        settings.setBattleKeyBindings(Map.of("LEFT", KeyEvent.VK_J),
                Map.of("HARD_DROP", KeyEvent.VK_K));
        settings.setWindowSizePreset(GameSettings.PRESET_SMALL);
        GameSettings loaded = new SettingsService(repository).current();
        assertEquals(settings.current(), loaded);
        KeyMapper mapper = new KeyMapper();
        mapper.updateBattleBindings(loaded.p1KeyBindings(), loaded.p2KeyBindings());
        assertEquals(new KeyMapper.BattleInput(1, GameAction.LEFT), mapper.mapBattle(KeyEvent.VK_J));
        assertEquals(new KeyMapper.BattleInput(2, GameAction.HARD_DROP), mapper.mapBattle(KeyEvent.VK_K));
        assertNull(mapper.mapBattle(KeyEvent.VK_A));
        assertNull(mapper.mapBattle(KeyEvent.VK_ENTER));
    }

    @Test
    void duplicateAndReservedKeysDoNotReplaceTheSavedSettings() {
        SettingsRepository repository = new SettingsRepository(directory.resolve("settings"));
        SettingsService settings = new SettingsService(repository);
        settings.update(GameSettings.defaultSettings());
        assertThrows(IllegalArgumentException.class,
                () -> settings.setP1KeyBindings(Map.of("LEFT", KeyEvent.VK_LEFT)));
        assertThrows(IllegalArgumentException.class,
                () -> settings.setP1KeyBindings(Map.of("LEFT", KeyEvent.VK_D)));
        assertThrows(IllegalArgumentException.class,
                () -> settings.setP2KeyBindings(Map.of("LEFT", KeyEvent.VK_ESCAPE)));
        assertEquals(GameSettings.defaultSettings(), settings.current());
        assertEquals(settings.current(), repository.load());
    }

    @Test
    void olderSettingsKeepTheirSinglePlayerKeysAndGainBattleDefaults() throws Exception {
        Path file = directory.resolve("legacy.properties");
        Files.writeString(file, "window.size.preset=0\nkey.LEFT=65\ndifficulty=EASY\n");
        GameSettings loaded = new SettingsRepository(file).load();
        assertEquals(GameSettings.PRESET_SMALL, loaded.windowSizePreset());
        assertEquals(KeyEvent.VK_A, loaded.keyBindings().get("LEFT"));
        assertEquals(GameSettings.DEFAULT_P1_KEY_BINDINGS, loaded.p1KeyBindings());
        assertEquals(GameSettings.DEFAULT_P2_KEY_BINDINGS, loaded.p2KeyBindings());
    }
}
