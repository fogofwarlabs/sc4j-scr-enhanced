package org.fogofwarlabs.sc4j.screnhanced.translation;

import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtension;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGameExtension;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Shows map texts and the texts of other players in the text language, translated by the run's translator ({@link ModContext#getTranslator}):
 * other players' chat while the setting {@value #TRANSLATE_CHAT_SETTING} is on and the texts of the map while the setting
 * {@value #TRANSLATE_MAP_TEXT_SETTING} is on ({@link TextTranslation}). The requests carry the translation contexts of the game in the
 * StarCraft: Remastered installation ({@link TranslationContexts}).
 * <p>
 * Every game gets a plugin that passes the key that shows the original texts to the translation ({@link OriginalTextKeyPlugin}).
 */
public final class TranslationExtension implements ScrClientExtension, ScrGameExtension {
    /**
     * The setting that turns the translation of other players' chat on.
     */
    public static final @NotNull String TRANSLATE_CHAT_SETTING = "translateChat";
    /**
     * The setting that turns the translation of the map's texts on.
     */
    public static final @NotNull String TRANSLATE_MAP_TEXT_SETTING = "translateMapText";

    private static final @NotNull SettingKey<Boolean> TRANSLATE_CHAT_KEY = SettingKey.of(TRANSLATE_CHAT_SETTING, Boolean.class);
    private static final @NotNull SettingKey<Boolean> TRANSLATE_MAP_TEXT_KEY = SettingKey.of(TRANSLATE_MAP_TEXT_SETTING, Boolean.class);

    /**
     * The key that shows the original texts, which the game plugins and the text translation of the run share.
     */
    private final @NotNull OriginalTextKey originalTextKey;

    /**
     * Creates a {@link TranslationExtension} instance whose key is not held.
     */
    public TranslationExtension() {
        this.originalTextKey = new OriginalTextKey();
    }

    /**
     * Creates the presenter of the client's texts, once, when the mod registers its client.
     * <p>
     * Creates the text translation of the run.
     *
     * @param context      the context of the mod, with its settings and the run's translator
     * @param installation the StarCraft: Remastered folder of the run
     * @return the created text translation, or {@code null} while both settings are off
     * @implSpec Starts reading the game terms of the translation contexts on the run's work scope while a setting is on.
     */
    @Override
    public @Nullable ScrTextPresenter createTextPresenter(@NotNull ModContext context, @NotNull LocalFolder installation) {
        SettingValues settings = context.getSettings();
        boolean chat = settings.get(TRANSLATE_CHAT_KEY);
        boolean mapText = settings.get(TRANSLATE_MAP_TEXT_KEY);

        if (!chat && !mapText) {
            return null;
        }

        TranslationContexts contexts = TranslationContexts.load(context.getWork(), installation, context.getLogger());

        return new TextTranslation(context.getTranslator(), contexts, this.originalTextKey, chat, mapText);
    }

    /**
     * Creates the extension's plugin of a game, once, when the game is created; the plugin lives as long as the game, so every new game, live,
     * replay or loaded saved game, starts with a new plugin. The simulation plugins of the game exist ({@link Game#findSimulationPlugin}).
     *
     * @param game the game, attached and not yet initialized
     * @return the created {@link OriginalTextKeyPlugin} instance
     */
    @Override
    public @NotNull ScrGamePlugin createPlugin(@NotNull Game game) {
        return new OriginalTextKeyPlugin(this.originalTextKey, game.getLocalClient().getLocalInterface(), () -> game.getEnd() != null);
    }
}
