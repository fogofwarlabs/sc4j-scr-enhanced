package org.fogofwarlabs.sc4j.screnhanced.translation;

import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatKind;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatSurface;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatText;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrShownText;
import org.fogofwarlabs.sc4j.scr.game.extension.ScrKeyInput;
import org.fogofwarlabs.sc4j.scr.game.trigger.eud.region.LocalInterfaceState;
import org.fogofwarlabs.sc4j.translate.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

/**
 * Tests which chat and map texts {@link TextTranslation} asks for, how it keeps and shows their answers and templates, and when it shows the
 * original texts.
 */
final class TextTranslationTest {
    private static final @NotNull Locale TARGET = Locale.KOREAN;
    /**
     * The translation contexts of the requests, with the players' terms only.
     */
    private static final @NotNull TranslationContexts CONTEXTS = TranslationContexts.create(GameTerms.EMPTY, SlangGlossary.load());

    /**
     * The chat mode of an open chat line to all players, and of a closed chat line.
     */
    private static final int OPEN_CHAT_MODE = 1;
    private static final int CLOSED_CHAT_MODE = 0;
    private static final int NO_MODIFIERS = 0;
    /**
     * The Windows virtual-key code of a key that does not show the original texts.
     */
    private static final int OTHER_VIRTUAL_KEY = 'A';

    /**
     * The message lines of a map menu of centered rows with a blank row and a colour code at the start of each row.
     */
    private static final @NotNull List<@NotNull String> SPEED_MENU_LINES = List.of("\u0013\u00071배속\r\n", "\r\n",
                                                                                   "\u0013\u0003게임 배속을 선택하세요!\r\n",
                                                                                   "\u0013\u00074배속" + " ".repeat(86) + "\u0007    2배속\r\n",
                                                                                   "\u0013\u00044배속은 렉 때문에 적용이 잘 안될 수 있습니다.\r\n",
                                                                                   "\u0013\u00073배속");

    private static @NotNull ScrKeyInput createKeyInput(int virtualKey, boolean pressed) {
        return new ScrKeyInput(virtualKey, pressed, NO_MODIFIERS);
    }


    @Test
    void present_chat_should_ask_once_with_the_chat_context_on_every_surface_and_kind() {
        RecordingTranslator translator = new RecordingTranslator();
        TextTranslation translation = new TextTranslation(translator, CONTEXTS, new OriginalTextKey(), true, false);
        TranslationContext chatContext = CONTEXTS.getContext(TextKind.CHAT, TARGET).join();
        int count = 0;

        for (ScrChatSurface surface : ScrChatSurface.values()) {
            for (ScrChatKind kind : ScrChatKind.values()) {
                ScrShownText shown = translation.presentChat(new ScrChatText("gg", 0, kind, surface, TARGET));

                Assertions.assertNotNull(shown, surface + " " + kind);
                Assertions.assertNull(shown.findShownText(), "No text before the translation came.");
                Assertions.assertEquals(++count, translator.getRequests().size(), "One request per text.");

                TranslationRequest request = translator.getRequests().getLast();

                Assertions.assertEquals("gg", request.getText());
                Assertions.assertEquals(TARGET, request.getTarget());
                Assertions.assertSame(chatContext, request.findContext());
                Assertions.assertEquals(TranslationPriority.INTERACTIVE, request.getPriority());
            }
        }
    }

    @Test
    void present_chat_should_show_the_translation_once_it_came() {
        RecordingTranslator translator = new RecordingTranslator();
        TextTranslation translation = new TextTranslation(translator, CONTEXTS, new OriginalTextKey(), true, false);
        ScrShownText shown = translation.presentChat(new ScrChatText("ㅎㅇ", 0, ScrChatKind.SAY, ScrChatSurface.GAME, TARGET));

        Assertions.assertNotNull(shown);

        translator.answer(0, "hi");

        Assertions.assertEquals("hi", shown.findShownText());
        Assertions.assertEquals(1, translator.getRequests().size());
    }

    @Test
    void present_chat_should_protect_the_emote_name_and_the_color_codes() {
        RecordingTranslator translator = new RecordingTranslator();
        TextTranslation translation = new TextTranslation(translator, CONTEXTS, new OriginalTextKey(), true, false);
        int nameLength = "Zeratul".length();

        translation.presentChat(new ScrChatText("Zeratul waves", nameLength, ScrChatKind.EMOTE, ScrChatSurface.CHANNEL, TARGET));
        translation.presentChat(new ScrChatText("\u0003go \u0004\u0005now", 0, ScrChatKind.SAY, ScrChatSurface.ROOM, TARGET));

        List<ProtectedSpan> emoteSpans = translator.getRequests().get(0).getProtectedSpans();
        List<ProtectedSpan> colorSpans = translator.getRequests().get(1).getProtectedSpans();

        Assertions.assertEquals(1, emoteSpans.size());
        Assertions.assertEquals(0, emoteSpans.getFirst().getStart());
        Assertions.assertEquals(nameLength, emoteSpans.getFirst().getEnd());
        Assertions.assertEquals(2, colorSpans.size());
        Assertions.assertEquals(0, colorSpans.get(0).getStart());
        Assertions.assertEquals(1, colorSpans.get(0).getEnd());
        Assertions.assertEquals(4, colorSpans.get(1).getStart());
        Assertions.assertEquals(6, colorSpans.get(1).getEnd());
    }

    @Test
    void present_chat_should_ask_for_nothing_while_chat_translation_is_off() {
        RecordingTranslator translator = new RecordingTranslator();
        TextTranslation translation = new TextTranslation(translator, CONTEXTS, new OriginalTextKey(), false, true);

        Assertions.assertNull(translation.presentChat(new ScrChatText("gg", 0, ScrChatKind.WHISPER, ScrChatSurface.GAME, TARGET)));
        Assertions.assertEquals(List.of(), translator.getRequests());
    }

    @Test
    void present_line_map_text_should_ask_each_line_with_its_own_digit_placeholders() {
        RecordingTranslator translator = new RecordingTranslator();
        TextTranslation translation = new TextTranslation(translator, CONTEXTS, new OriginalTextKey(), false, true);
        String pairSpaces = " ".repeat(86);
        List<ScrShownText> shown = SPEED_MENU_LINES.stream().map(line -> translation.presentLineMapText(line, TARGET)).toList();

        Assertions.assertEquals(List.of("\u0013\u0007101배속\r\n",
                                        "\u0013\u0003게임 배속을 선택하세요!\r\n",
                                        "\u0013\u0007101배속" + pairSpaces + "\u0007    102배속\r\n",
                                        "\u0013\u0004101배속은 렉 때문에 적용이 잘 안될 수 있습니다.\r\n",
                                        "\u0013\u0007101배속"),
                                translator.getRequests().stream().map(TranslationRequest::getText).toList(),
                                "Each line with letters is asked for with its own digit placeholders; a blank line is not asked for.");

        translator.answer(0, "\u0013\u0007101x speed\r\n");
        translator.answer(1, "\u0013\u0003Choose the game speed!\r\n");
        translator.answer(2, "\u0013\u0007101x speed" + pairSpaces + "\u0007    102x speed\r\n");
        translator.answer(3, "\u0013\u0004101x speed may not apply well because of lag.\r\n");
        translator.answer(4, "\u0013\u0007101x speed");

        String[] expected = {"\u0013\u00071x speed\r\n",
                             null,
                             "\u0013\u0003Choose the game speed!\r\n",
                             "\u0013\u00074x speed" + pairSpaces + "\u0007    2x speed\r\n",
                             "\u0013\u00044x speed may not apply well because of lag.\r\n",
                             "\u0013\u00073x speed"};

        for (int line = 0; line < expected.length; line++) {
            ScrShownText answer = shown.get(line);

            Assertions.assertNotNull(answer);
            Assertions.assertEquals(expected[line], answer.findShownText(), "Line " + line);
        }

        Assertions.assertEquals(5, translator.getRequests().size(), "The answers ask for nothing more.");
    }

    @Test
    void present_line_map_text_should_ask_for_a_status_row_as_a_template_and_not_for_text_art() {
        RecordingTranslator translator = new RecordingTranslator();
        TextTranslation translation = new TextTranslation(translator, CONTEXTS, new OriginalTextKey(), false, true);
        String row = "\u0013\u0004:+: \u001FWave: \u00047 \u0002| \u0011시대: \u0004고대시대 \u0002| \u0008적군 수: \u000412/300 \u0004:+:";
        ScrShownText art = translation.presentLineMapText("|==#==|  ##  |==#==| ok", TARGET);
        ScrShownText status = translation.presentLineMapText(row, TARGET);

        Assertions.assertNotNull(art);
        Assertions.assertNotNull(status);
        Assertions.assertEquals(List.of("\u0013\u0004:+: \u001FWave: \u0004101 \u0002| \u0011시대: \u0004고대시대 \u0002| \u0008적군 수: \u0004102/103 \u0004:+:"),
                                translator.getRequests().stream().map(TranslationRequest::getText).toList(),
                                "The status row is asked for as a template and the text art not at all.");

        translator.answer(0, "\u0013\u0004:+: \u001FWave: \u0004101 \u0002| \u0011Era: \u0004Ancient \u0002| \u0008Enemies: \u0004102/103 \u0004:+:");

        Assertions.assertNull(art.findShownText());
        Assertions.assertEquals("\u0013\u0004:+: \u001FWave: \u00047 \u0002| \u0011Era: \u0004Ancient \u0002| \u0008Enemies: \u000412/300 \u0004:+:",
                                status.findShownText());
    }

    @Test
    void find_presented_map_text_should_know_a_text_whose_numbers_changed_without_asking() {
        RecordingTranslator translator = new RecordingTranslator();
        TextTranslation translation = new TextTranslation(translator, CONTEXTS, new OriginalTextKey(), false, true);

        Assertions.assertNull(translation.findPresentedMapText("Vague 3 sur 10", TARGET), "Nothing is known before a text was asked for.");
        Assertions.assertNotNull(translation.presentLineMapText("Vague 3 sur 10", TARGET));
        Assertions.assertNull(translation.findPresentedMapText("Vague 4 sur 10", TARGET), "Nothing is known before the translation came.");

        translator.answer(0, "Wave 101 of 102");

        Assertions.assertEquals("Wave 4 of 10", translation.findPresentedMapText("Vague 4 sur 10", TARGET));
        Assertions.assertNull(translation.findPresentedMapText("Vague finale", TARGET));
        Assertions.assertEquals(1, translator.getRequests().size());
    }

    @Test
    void present_line_map_text_should_ask_for_nothing_while_map_text_translation_is_off() {
        RecordingTranslator translator = new RecordingTranslator();
        TextTranslation translation = new TextTranslation(translator, CONTEXTS, new OriginalTextKey(), true, false);

        Assertions.assertNull(translation.presentLineMapText("Défendez la base", TARGET));
        Assertions.assertNull(translation.findPresentedMapText("Défendez la base", TARGET));
        Assertions.assertFalse(translation.presentsMapTexts());
        Assertions.assertEquals(List.of(), translator.getRequests());
    }

    @Test
    void shows_original_texts_should_follow_the_held_key() {
        OriginalTextKey key = new OriginalTextKey();
        LocalInterfaceState localInterface = new LocalInterfaceState();
        OriginalTextKeyPlugin plugin = new OriginalTextKeyPlugin(key, localInterface, () -> false);
        TextTranslation translation = new TextTranslation(new RecordingTranslator(), CONTEXTS, key, true, true);

        localInterface.setChatMode(CLOSED_CHAT_MODE);

        Assertions.assertFalse(translation.showsOriginalTexts());
        Assertions.assertFalse(plugin.onKeyInput(createKeyInput(OriginalTextKey.VIRTUAL_KEY, true)), "The press is not consumed.");
        Assertions.assertTrue(translation.showsOriginalTexts(), "The originals show while the key is held.");
        Assertions.assertFalse(plugin.onKeyInput(createKeyInput(OTHER_VIRTUAL_KEY, false)));
        Assertions.assertTrue(translation.showsOriginalTexts(), "Another key changes nothing.");
        Assertions.assertFalse(plugin.onKeyInput(createKeyInput(OriginalTextKey.VIRTUAL_KEY, false)), "The release is not consumed.");
        Assertions.assertFalse(translation.showsOriginalTexts(), "The translations show again after the release.");
    }

    @Test
    void shows_original_texts_should_be_false_while_the_chat_line_is_open() {
        OriginalTextKey key = new OriginalTextKey();
        LocalInterfaceState localInterface = new LocalInterfaceState();
        OriginalTextKeyPlugin plugin = new OriginalTextKeyPlugin(key, localInterface, () -> false);
        TextTranslation translation = new TextTranslation(new RecordingTranslator(), CONTEXTS, key, true, true);

        localInterface.setChatMode(CLOSED_CHAT_MODE);
        plugin.onKeyInput(createKeyInput(OriginalTextKey.VIRTUAL_KEY, true));
        localInterface.setChatMode(OPEN_CHAT_MODE);

        Assertions.assertFalse(translation.showsOriginalTexts(), "The key types into the open chat line.");

        localInterface.setChatMode(CLOSED_CHAT_MODE);

        Assertions.assertTrue(translation.showsOriginalTexts(), "The held key shows the originals again once the chat line closed.");
    }

    @Test
    void shows_original_texts_should_be_false_once_the_game_of_the_held_key_ended() {
        OriginalTextKey key = new OriginalTextKey();
        LocalInterfaceState localInterface = new LocalInterfaceState();
        boolean[] ended = {false};
        OriginalTextKeyPlugin plugin = new OriginalTextKeyPlugin(key, localInterface, () -> ended[0]);
        TextTranslation translation = new TextTranslation(new RecordingTranslator(), CONTEXTS, key, true, true);

        localInterface.setChatMode(CLOSED_CHAT_MODE);
        plugin.onKeyInput(createKeyInput(OriginalTextKey.VIRTUAL_KEY, true));
        ended[0] = true;

        Assertions.assertFalse(translation.showsOriginalTexts(), "A key held as the game ended shows no originals on the next screens.");
    }

    @Test
    void shows_original_texts_should_be_false_once_the_game_of_the_held_key_closed() {
        OriginalTextKey key = new OriginalTextKey();
        LocalInterfaceState closedInterface = new LocalInterfaceState();
        LocalInterfaceState localInterface = new LocalInterfaceState();
        OriginalTextKeyPlugin closed = new OriginalTextKeyPlugin(key, closedInterface, () -> false);
        OriginalTextKeyPlugin plugin = new OriginalTextKeyPlugin(key, localInterface, () -> false);
        TextTranslation translation = new TextTranslation(new RecordingTranslator(), CONTEXTS, key, true, true);

        localInterface.setChatMode(CLOSED_CHAT_MODE);
        plugin.onKeyInput(createKeyInput(OriginalTextKey.VIRTUAL_KEY, true));
        closed.close();

        Assertions.assertTrue(translation.showsOriginalTexts(), "The close of another game leaves the key held.");

        plugin.close();

        Assertions.assertFalse(translation.showsOriginalTexts());
    }

    @Test
    void translate_map_text_should_ask_once_per_text_and_answer_once_the_translation_came() {
        RecordingTranslator translator = new RecordingTranslator();
        TextTranslation translation = new TextTranslation(translator, CONTEXTS, new OriginalTextKey(), false, true);
        TextTranslation.Answer first = translation.translateMapText("Defend the base", TARGET);
        TextTranslation.Answer second = translation.translateMapText("Defend the base", TARGET);

        Assertions.assertNotNull(first);
        Assertions.assertSame(first, second, "A text shown again finds its answer.");
        Assertions.assertEquals(1, translator.getRequests().size());
        Assertions.assertNull(first.findTranslatedText(), "No text before the translation came.");
        Assertions.assertEquals("Defend the base", translation.presentMapText("Defend the base", TARGET));

        translator.answer(0, "기지를 지켜라");

        Assertions.assertEquals("기지를 지켜라", first.findTranslatedText());
        Assertions.assertEquals("기지를 지켜라", translation.presentMapText("Defend the base", TARGET));
        Assertions.assertEquals(1, translator.getRequests().size());
    }

    @Test
    void digit_runs_share_one_template_translation() {
        RecordingTranslator translator = new RecordingTranslator();
        TextTranslation translation = new TextTranslation(translator, CONTEXTS, new OriginalTextKey(), false, true);
        TextTranslation.Answer third = translation.translateMapText("Wave 3 - 120 seconds left", TARGET);

        Assertions.assertNotNull(third);
        Assertions.assertEquals("Wave 101 - 102 seconds left", translator.getRequests().getFirst().getText());

        translator.answer(0, "웨이브 101 - 102초 남음");

        Assertions.assertEquals("웨이브 3 - 120초 남음", third.findTranslatedText());
        Assertions.assertEquals("웨이브 4 - 119초 남음", translation.presentMapText("Wave 4 - 119 seconds left", TARGET),
                                "A text with other numbers uses the translated template at once.");
        Assertions.assertEquals(1, translator.getRequests().size());
    }

    @Test
    void a_template_whose_placeholders_do_not_come_back_asks_for_the_exact_text() {
        RecordingTranslator translator = new RecordingTranslator();
        TextTranslation translation = new TextTranslation(translator, CONTEXTS, new OriginalTextKey(), false, true);
        TextTranslation.Answer answer = translation.translateMapText("Wave 3 of 9 incoming", TARGET);

        Assertions.assertNotNull(answer);

        translator.answer(0, "102번째 웨이브가 온다");

        Assertions.assertNull(answer.findTranslatedText());
        Assertions.assertEquals(List.of("Wave 101 of 102 incoming", "Wave 3 of 9 incoming"),
                                translator.getRequests().stream().map(TranslationRequest::getText).toList());

        translator.answer(1, "9개 중 3번째 웨이브가 온다");

        Assertions.assertEquals("9개 중 3번째 웨이브가 온다", answer.findTranslatedText());
    }

    @Test
    void text_art_is_not_asked_for() {
        RecordingTranslator translator = new RecordingTranslator();
        TextTranslation translation = new TextTranslation(translator, CONTEXTS, new OriginalTextKey(), false, true);

        Assertions.assertFalse(TextTranslation.isTranslatable("|==#==|  ##  |==#==| ok"));
        Assertions.assertFalse(TextTranslation.isTranslatable("\u0004 \u0005"));
        Assertions.assertFalse(TextTranslation.isTranslatable("\u0013\u0004■■■■□□□□■■■■"), "A block drawing.");
        Assertions.assertFalse(TextTranslation.isTranslatable("\u0013━━━━━━━━━━━━━━━━━━━━"), "A rule.");
        Assertions.assertFalse(TextTranslation.isTranslatable("▣▤▣▤▣▤  ■ □ ■ □ ■ □"), "Spaced and alternating symbols.");
        Assertions.assertFalse(TextTranslation.isTranslatable("ㅡㅡㅡㅡㅡㅡㅡㅡ"), "A row of one repeated letter.");
        Assertions.assertFalse(TextTranslation.isTranslatable("A   B   C   D   E"), "Isolated letters.");
        Assertions.assertFalse(TextTranslation.isTranslatable("\u0007★★★☆☆ 3/5"), "Symbols and digits.");
        Assertions.assertTrue(TextTranslation.isTranslatable("\u0004Kill 25 Zerglings!"));
        Assertions.assertEquals("<<==>>", translation.presentMapText("<<==>>", TARGET));
        Assertions.assertEquals("■ □ ■ □", translation.presentMapText("■ □ ■ □", TARGET));
        Assertions.assertEquals(List.of(), translator.getRequests());
    }

    @Test
    void status_rows_and_labels_with_digits_and_separators_are_asked_for() {
        RecordingTranslator translator = new RecordingTranslator();
        TextTranslation translation = new TextTranslation(translator, CONTEXTS, new OriginalTextKey(), false, true);
        String row = "\u0013\u0004:+: \u001FWave: \u00040 \u0002| \u0011시대: \u0004고대시대 \u0002| \u0007병력 총 가치: \u0004300 \u0002| " +
                     "\u0010문화력: \u00040 \u0002| \u0008적군 수: \u00040/300 \u0004:+:";
        String changed = row.replace("Wave: \u00040", "Wave: \u00041")
                            .replace("\u0004300 ", "\u0004450 ")
                            .replace("문화력: \u00040", "문화력: \u00042")
                            .replace("\u00040/300", "\u000412/300");

        Assertions.assertTrue(TextTranslation.isTranslatable(":: 병마용 ::"), "A name between separators.");
        Assertions.assertTrue(TextTranslation.isTranslatable("\u0013\u001F난이도: \u0004★☆☆☆☆ \u0015| \u001F적 유닛 쉴드 0%"), "A rating row.");
        Assertions.assertTrue(TextTranslation.isTranslatable("\u0011문화력: \u0004600"));
        Assertions.assertTrue(TextTranslation.isTranslatable("벽"), "A text of one letter.");

        TextTranslation.Answer answer = translation.translateMapText(row, TARGET);

        Assertions.assertNotNull(answer);
        Assertions.assertEquals(List.of("\u0013\u0004:+: \u001FWave: \u0004101 \u0002| \u0011시대: \u0004고대시대 \u0002| \u0007병력 총 가치: \u0004102 \u0002| " +
                                        "\u0010문화력: \u0004103 \u0002| \u0008적군 수: \u0004104/105 \u0004:+:"),
                                translator.getRequests().stream().map(TranslationRequest::getText).toList(),
                                "The status row is asked for as a template.");

        translator.answer(0, "\u0013\u0004:+: \u001FWave: \u0004101 \u0002| \u0011Era: \u0004Ancient \u0002| \u0007Total value: \u0004102 \u0002| " +
                             "\u0010Culture: \u0004103 \u0002| \u0008Enemies: \u0004104/105 \u0004:+:");

        Assertions.assertEquals("\u0013\u0004:+: \u001FWave: \u00041 \u0002| \u0011Era: \u0004Ancient \u0002| \u0007Total value: \u0004450 \u0002| " +
                                "\u0010Culture: \u00042 \u0002| \u0008Enemies: \u000412/300 \u0004:+:",
                                translation.presentMapText(changed, TARGET),
                                "A row with other values uses the translated template.");
        Assertions.assertEquals(1, translator.getRequests().size());
    }

    @Test
    void map_text_translation_off_asks_for_nothing() {
        RecordingTranslator translator = new RecordingTranslator();
        TextTranslation translation = new TextTranslation(translator, CONTEXTS, new OriginalTextKey(), true, false);

        Assertions.assertNull(translation.translateMapText("Defend the base", TARGET));
        Assertions.assertEquals("Defend the base", translation.presentMapText("Defend the base", TARGET));
        Assertions.assertEquals(List.of(), translator.getRequests());
    }

    @Test
    void requests_carry_the_context_of_their_kind_and_target_language() {
        RecordingTranslator translator = new RecordingTranslator();
        TextTranslation translation = new TextTranslation(translator, CONTEXTS, new OriginalTextKey(), true, true);

        translation.translateChat("ㅎㅇ 멀티 먹을게", 0, TARGET);
        translation.translateMapText("Defend the base", TARGET);
        translation.translateChat("앞마당 지켜줘", 0, Locale.ENGLISH);

        List<TranslationRequest> requests = translator.getRequests();
        TranslationContext englishChat = CONTEXTS.getContext(TextKind.CHAT, Locale.ENGLISH).join();

        Assertions.assertEquals(3, requests.size());
        Assertions.assertSame(CONTEXTS.getContext(TextKind.CHAT, TARGET).join(), requests.get(0).findContext());
        Assertions.assertSame(CONTEXTS.getContext(TextKind.MAP_TEXT, TARGET).join(), requests.get(1).findContext());
        Assertions.assertSame(englishChat, requests.get(2).findContext());
        Assertions.assertEquals(TextKind.CHAT.getLabel(), englishChat.getTextKind());
        Assertions.assertTrue(englishChat.getGlossary().contains(new GlossaryEntry("멀티", Locale.ENGLISH, "expansion")));
    }
}
