package spireagent;

import basemod.BaseMod;
import basemod.ModLabel;
import basemod.ModLabeledButton;
import basemod.ModPanel;
import basemod.ModTextInput;
import basemod.interfaces.PostInitializeSubscriber;
import basemod.interfaces.PostRenderSubscriber;
import basemod.interfaces.PostUpdateSubscriber;
import basemod.interfaces.TextReceiver;
import basemod.patches.com.megacrit.cardcrawl.helpers.input.ScrollInputProcessor.TextInput;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.evacipated.cardcrawl.modthespire.lib.SpireInitializer;
import com.megacrit.cardcrawl.core.Settings;
import com.megacrit.cardcrawl.dungeons.AbstractDungeon;
import com.megacrit.cardcrawl.helpers.FontHelper;
import com.megacrit.cardcrawl.helpers.ImageMaster;
import com.megacrit.cardcrawl.vfx.ThoughtBubble;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import spireagent.ai.AdviceMode;
import spireagent.ai.OpenAiCompatibleClient;
import spireagent.model.GameSnapshot;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;

@SpireInitializer
public class SpireAgentMod implements PostInitializeSubscriber, PostUpdateSubscriber, PostRenderSubscriber {
    public static final String MOD_ID = "spireagent";
    private static final Logger LOGGER = LogManager.getLogger(MOD_ID);

    private static final float BUBBLE_DURATION_SECONDS = 2.8F;
    private static final int BUBBLE_MAX_LINE_CHARS = 18;
    private static final int BUBBLE_MAX_LINES = 3;

    private static final float CHAT_PANEL_W = 560.0F;
    private static final float CHAT_PANEL_H = 390.0F;
    private static final int CHAT_MAX_VISIBLE_LINES = 10;
    private static final int CHAT_LINE_CHARS = 26;
    private static final int CHAT_INPUT_MAX_CHARS = 120;

    private final OpenAiCompatibleClient client = new OpenAiCompatibleClient();
    private final AtomicBoolean requestInFlight = new AtomicBoolean(false);
    private final ExecutorService worker = Executors.newSingleThreadExecutor(new DaemonThreadFactory());
    private final Object chatLock = new Object();
    private final ArrayList<ChatMessage> chatMessages = new ArrayList<ChatMessage>();
    private final InlineChatTextReceiver inlineTextReceiver = new InlineChatTextReceiver();

    private volatile String queuedBubbleText;
    private volatile String lastAdvice;
    private volatile String chatStatus = "就绪";

    private boolean startupHintShown;
    private boolean chatVisible = true;
    private boolean chatInputMode;
    private final StringBuilder chatInputBuffer = new StringBuilder();

    private Texture badgeTexture;
    private ModLabel statusLabel;
    private ThoughtBubble activeBubble;

    public static void initialize() {
        new SpireAgentMod();
    }

    public SpireAgentMod() {
        BaseMod.subscribe(this);
    }

    @Override
    public void receivePostInitialize() {
        LOGGER.info("[SpireAgent] initialized");
        LOGGER.info("[SpireAgent] hotkeys: F8/F9/F10 advice, F5 chat input, F6 chat panel toggle, F7 replay summary");
        registerSettingsPanel();
        addChat("system", "聊天区已启用。");
    }

    @Override
    public void receivePostUpdate() {
        flushBubble();
        showStartupHint();

        if (Gdx.input.isKeyJustPressed(Input.Keys.F6)) {
            chatVisible = !chatVisible;
            queueBubble(chatVisible ? "SpireAgent: 已显示聊天区。" : "SpireAgent: 已隐藏聊天区。");
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.F5)) {
            startInlineChatInput();
        }

        if (chatInputMode) {
            if (!TextInput.isTextInputActive()) {
                chatInputMode = false;
            }
            return;
        }

        if (Gdx.input.isKeyJustPressed(Input.Keys.F7)) {
            if (lastAdvice != null) {
                queueBubble(toBubbleSummary(lastAdvice));
            } else {
                queueBubble("SpireAgent: 还没有建议，先按 F8/F9/F10 或 F5。");
            }
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.F8)) {
            triggerAdvice(AdviceMode.GENERAL);
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.F9)) {
            triggerAdvice(AdviceMode.CARD_PICK);
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.F10)) {
            triggerAdvice(AdviceMode.ROUTE_AND_DECK);
        }
    }

    @Override
    public void receivePostRender(SpriteBatch sb) {
        if (!chatVisible || sb == null || AbstractDungeon.player == null) {
            return;
        }

        float panelW = CHAT_PANEL_W * Settings.scale;
        float panelH = CHAT_PANEL_H * Settings.scale;
        float x = 24.0F * Settings.scale;
        float y = Settings.HEIGHT - panelH - (145.0F * Settings.scale);

        drawRect(sb, x, y, panelW, panelH, new Color(0.03f, 0.05f, 0.08f, 0.78f));
        drawRect(sb, x + 3.0F * Settings.scale, y + panelH - (38.0F * Settings.scale), panelW - 6.0F * Settings.scale, 35.0F * Settings.scale, new Color(0.12f, 0.17f, 0.24f, 0.95f));

        float tx = x + (14.0F * Settings.scale);
        float titleY = y + panelH - (12.0F * Settings.scale);
        FontHelper.renderFontLeftTopAligned(sb, FontHelper.buttonLabelFont, "SpireAgent Chat", tx, titleY, new Color(0.96f, 0.95f, 0.80f, 1.0f));
        FontHelper.renderFontLeftTopAligned(sb, FontHelper.cardDescFont_N, "状态: " + safeSingleLine(chatStatus), tx, titleY - (30.0F * Settings.scale), new Color(0.77f, 0.86f, 0.97f, 1.0f));

        float inputAreaH = 86.0F * Settings.scale;
        float inputY = y + (10.0F * Settings.scale);
        drawRect(sb, x + (8.0F * Settings.scale), inputY, panelW - (16.0F * Settings.scale), inputAreaH - (8.0F * Settings.scale), new Color(0.08f, 0.11f, 0.16f, 0.95f));
        String helpText = chatInputMode ? "输入中（回车发送）" : "准备就绪（按 F5 输入）";
        FontHelper.renderFontLeftTopAligned(sb, FontHelper.cardDescFont_N, helpText, tx, inputY + (62.0F * Settings.scale), new Color(0.86f, 0.88f, 0.93f, 1.0f));

        String inputText = chatInputBuffer.toString();
        if (chatInputMode && isCaretVisible()) {
            inputText = inputText + "|";
        }
        String inputRender = tailByChars(inputText, 42);
        FontHelper.renderFontLeftTopAligned(sb, FontHelper.cardDescFont_N, "输入> " + inputRender, tx, inputY + (34.0F * Settings.scale), new Color(0.95f, 0.95f, 0.95f, 1.0f));

        List<RenderLine> lines = buildRenderLines();
        float lineY = y + panelH - (72.0F * Settings.scale);
        float lineStep = 24.0F * Settings.scale;
        for (int i = 0; i < lines.size(); i++) {
            RenderLine line = lines.get(i);
            if (lineY < inputY + inputAreaH + (8.0F * Settings.scale)) {
                break;
            }
            FontHelper.renderFontLeftTopAligned(sb, FontHelper.cardDescFont_N, line.text, tx, lineY, line.color);
            lineY -= lineStep;
        }
    }

    private void showStartupHint() {
        if (startupHintShown || AbstractDungeon.player == null) {
            return;
        }
        startupHintShown = true;
        queueBubble("SpireAgent 已加载: F5 聊天, F8/F9/F10 快捷建议。");
    }

    private void startInlineChatInput() {
        if (AbstractDungeon.player == null) {
            queueBubble("SpireAgent: 进入对局后再使用聊天。");
            return;
        }
        if (!SpireAgentConfig.hasApiKey()) {
            queueBubble("SpireAgent: 缺少 API Key，请到 Mods -> SpireAgent 设置里填写。");
            return;
        }
        if (chatInputMode) {
            queueBubble("SpireAgent: 已在输入模式。");
            return;
        }
        chatInputBuffer.setLength(0);
        inlineTextReceiver.activate();
        TextInput.startTextReceiver(inlineTextReceiver);
        chatInputMode = true;
        chatStatus = "输入中";
        queueBubble("SpireAgent: 已进入游戏内输入模式。");
    }

    private void appendToInput(String value) {
        if (value == null || value.isEmpty()) {
            return;
        }
        String cleaned = value.replace("\t", " ");
        int remaining = CHAT_INPUT_MAX_CHARS - chatInputBuffer.length();
        if (remaining <= 0) {
            return;
        }
        if (cleaned.length() > remaining) {
            cleaned = cleaned.substring(0, remaining);
        }
        chatInputBuffer.append(cleaned);
    }

    private void submitChatMessage(final String userMessage) {
        if (!requestInFlight.compareAndSet(false, true)) {
            queueBubble("SpireAgent: AI 正在回复上一条。");
            return;
        }

        final GameSnapshot snapshot = collectSnapshotWithRouteRetry(AdviceMode.GENERAL);
        final List<OpenAiCompatibleClient.ChatTurn> history = snapshotChatTurns();
        addChat("user", userMessage);
        chatStatus = "AI 正在思考...";
        queueBubble("SpireAgent: 已发送，回复将显示在左侧聊天区。");

        worker.submit(new Runnable() {
            @Override
            public void run() {
                try {
                    String reply = client.requestChat(snapshot, history, userMessage);
                    lastAdvice = reply;
                    addChat("assistant", reply);
                    chatStatus = "已回复";
                    AdviceLogWriter.append(AdviceMode.GENERAL, snapshot, "Q: " + userMessage + "\nA: " + reply, null);
                    queueBubble(toBubbleSummary(reply));
                } catch (Exception e) {
                    String message = "请求失败: " + shorten(e.getMessage(), 120);
                    addChat("system", message);
                    chatStatus = "请求失败，请检查 API 配置和网络。";
                    AdviceLogWriter.append(AdviceMode.GENERAL, snapshot, null, message);
                    queueBubble("SpireAgent: " + shorten(message, 90));
                    LOGGER.error("[SpireAgent] chat request failed", e);
                } finally {
                    requestInFlight.set(false);
                }
            }
        });
    }

    private List<OpenAiCompatibleClient.ChatTurn> snapshotChatTurns() {
        ArrayList<OpenAiCompatibleClient.ChatTurn> turns = new ArrayList<OpenAiCompatibleClient.ChatTurn>();
        synchronized (chatLock) {
            for (int i = 0; i < chatMessages.size(); i++) {
                ChatMessage message = chatMessages.get(i);
                if ("user".equals(message.role) || "assistant".equals(message.role)) {
                    turns.add(new OpenAiCompatibleClient.ChatTurn(message.role, message.content));
                }
            }
        }
        return turns;
    }

    private void addChat(String role, String text) {
        if (text == null) {
            return;
        }
        String normalized = text.replace("\r", " ").replace("\t", " ").replaceAll("\\s+", " ").trim();
        if (normalized.isEmpty()) {
            return;
        }
        synchronized (chatLock) {
            chatMessages.add(new ChatMessage(role, normalized));
            while (chatMessages.size() > 40) {
                chatMessages.remove(0);
            }
        }
    }

    private List<RenderLine> buildRenderLines() {
        ArrayList<RenderLine> lines = new ArrayList<RenderLine>();
        synchronized (chatLock) {
            for (int i = 0; i < chatMessages.size(); i++) {
                ChatMessage message = chatMessages.get(i);
                String prefix = rolePrefix(message.role);
                Color color = roleColor(message.role);
                List<String> wrapped = wrapByChars(message.content, CHAT_LINE_CHARS - 3);
                if (wrapped.isEmpty()) {
                    continue;
                }
                lines.add(new RenderLine(prefix + wrapped.get(0), color));
                for (int j = 1; j < wrapped.size(); j++) {
                    lines.add(new RenderLine("   " + wrapped.get(j), color));
                }
            }
        }

        if (lines.size() <= CHAT_MAX_VISIBLE_LINES) {
            return lines;
        }
        return new ArrayList<RenderLine>(lines.subList(lines.size() - CHAT_MAX_VISIBLE_LINES, lines.size()));
    }

    private String rolePrefix(String role) {
        if ("assistant".equals(role)) {
            return "AI: ";
        }
        if ("system".equals(role)) {
            return "系统: ";
        }
        return "你: ";
    }

    private Color roleColor(String role) {
        if ("assistant".equals(role)) {
            return new Color(0.78f, 0.93f, 0.80f, 1.0f);
        }
        if ("system".equals(role)) {
            return new Color(0.92f, 0.84f, 0.62f, 1.0f);
        }
        return new Color(0.85f, 0.88f, 0.97f, 1.0f);
    }

    private List<String> wrapByChars(String text, int charsPerLine) {
        ArrayList<String> result = new ArrayList<String>();
        if (text == null || text.isEmpty()) {
            return result;
        }
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '\n') {
                if (line.length() > 0) {
                    result.add(line.toString());
                    line.setLength(0);
                }
                continue;
            }
            line.append(ch);
            if (line.length() >= charsPerLine) {
                result.add(line.toString());
                line.setLength(0);
            }
        }
        if (line.length() > 0) {
            result.add(line.toString());
        }
        return result;
    }

    private void drawRect(SpriteBatch sb, float x, float y, float w, float h, Color color) {
        Color prev = sb.getColor().cpy();
        sb.setColor(color);
        sb.draw(ImageMaster.WHITE_SQUARE_IMG, x, y, w, h);
        sb.setColor(prev);
    }

    private void registerSettingsPanel() {
        ModPanel panel = new ModPanel();

        final float leftX = 320.0F;
        final float inputWidth = 760.0F;
        final float inputHeight = 38.0F;
        final float rightButtonX = leftX + inputWidth + 26.0F;

        panel.addUIElement(new ModLabel("SpireAgent API 设置", leftX, 770.0F, panel, new java.util.function.Consumer<ModLabel>() {
            @Override
            public void accept(ModLabel modLabel) {
            }
        }));

        panel.addUIElement(new ModLabel("API Key", leftX, 710.0F, panel, new java.util.function.Consumer<ModLabel>() {
            @Override
            public void accept(ModLabel modLabel) {
            }
        }));
        final ModTextInput apiKeyInput = new ModTextInput(
            nullToEmpty(SpireAgentConfig.apiKeyForSettings()),
            leftX,
            668.0F,
            inputWidth,
            inputHeight,
            panel,
            new java.util.function.Consumer<ModTextInput>() {
                @Override
                public void accept(ModTextInput modTextInput) {
                }
            }
        );
        apiKeyInput.setCharacterLimit(300);
        panel.addUIElement(apiKeyInput);
        panel.addUIElement(new ModLabeledButton("粘贴剪贴板", rightButtonX, 670.0F, panel, new java.util.function.Consumer<ModLabeledButton>() {
            @Override
            public void accept(ModLabeledButton modLabeledButton) {
                String clipboardText = readClipboardText();
                if (clipboardText == null) {
                    queueBubble("SpireAgent: 剪贴板为空或不可读。");
                    return;
                }
                String normalized = clipboardText.replace("\r", "").replace("\n", "").trim();
                if (normalized.length() > 300) {
                    normalized = normalized.substring(0, 300);
                }
                apiKeyInput.setText(normalized);
                queueBubble("SpireAgent: 已从剪贴板粘贴 API Key。");
            }
        }));
        panel.addUIElement(new ModLabel(
            "提示: 输入框不支持 Ctrl+V，请使用右侧按钮粘贴。",
            leftX,
            630.0F,
            new Color(0.95f, 0.78f, 0.56f, 1.0f),
            panel,
            new java.util.function.Consumer<ModLabel>() {
                @Override
                public void accept(ModLabel modLabel) {
                }
            }
        ));

        panel.addUIElement(new ModLabel("API Base (留空则默认 OpenAI)", leftX, 575.0F, panel, new java.util.function.Consumer<ModLabel>() {
            @Override
            public void accept(ModLabel modLabel) {
            }
        }));
        final ModTextInput apiBaseInput = new ModTextInput(
            nullToEmpty(SpireAgentConfig.apiBaseForSettings()),
            leftX,
            533.0F,
            inputWidth,
            inputHeight,
            panel,
            new java.util.function.Consumer<ModTextInput>() {
                @Override
                public void accept(ModTextInput modTextInput) {
                }
            }
        );
        apiBaseInput.setCharacterLimit(300);
        panel.addUIElement(apiBaseInput);

        panel.addUIElement(new ModLabel("Model", leftX, 478.0F, panel, new java.util.function.Consumer<ModLabel>() {
            @Override
            public void accept(ModLabel modLabel) {
            }
        }));
        final ModTextInput modelInput = new ModTextInput(
            nullToEmpty(SpireAgentConfig.modelForSettings()),
            leftX,
            436.0F,
            420.0F,
            inputHeight,
            panel,
            new java.util.function.Consumer<ModTextInput>() {
                @Override
                public void accept(ModTextInput modTextInput) {
                }
            }
        );
        modelInput.setCharacterLimit(120);
        panel.addUIElement(modelInput);

        statusLabel = new ModLabel("状态: 未保存", leftX, 347.0F, new Color(0.83f, 0.87f, 0.92f, 1.0f), panel, new java.util.function.Consumer<ModLabel>() {
            @Override
            public void accept(ModLabel modLabel) {
            }
        });
        panel.addUIElement(statusLabel);

        panel.addUIElement(new ModLabeledButton("保存配置", leftX, 378.0F, panel, new java.util.function.Consumer<ModLabeledButton>() {
            @Override
            public void accept(ModLabeledButton modLabeledButton) {
                saveSettings(apiKeyInput.getCurrentText(), apiBaseInput.getCurrentText(), modelInput.getCurrentText());
            }
        }));

        panel.addUIElement(new ModLabel(
            "配置文件: ~/.spireagent/config.properties",
            leftX,
            288.0F,
            new Color(0.80f, 0.85f, 0.90f, 1.0f),
            panel,
            new java.util.function.Consumer<ModLabel>() {
                @Override
                public void accept(ModLabel modLabel) {
                }
            }
        ));
        panel.addUIElement(new ModLabel(
            "注意: 如果设置了 SPIREAGENT_* 环境变量，会覆盖设置页内容。",
            leftX,
            252.0F,
            new Color(0.95f, 0.55f, 0.45f, 1.0f),
            panel,
            new java.util.function.Consumer<ModLabel>() {
                @Override
                public void accept(ModLabel modLabel) {
                }
            }
        ));

        badgeTexture = createBadgeTexture();
        BaseMod.registerModBadge(
            badgeTexture,
            "SpireAgent",
            "SpireAgent",
            "LLM coach for card picks, route planning, and deck convergence.",
            panel
        );
    }

    private Texture createBadgeTexture() {
        Pixmap pixmap = new Pixmap(128, 128, Pixmap.Format.RGBA8888);
        pixmap.setColor(new Color(0.14f, 0.16f, 0.19f, 1.0f));
        pixmap.fill();

        pixmap.setColor(new Color(0.96f, 0.44f, 0.20f, 1.0f));
        pixmap.fillRectangle(16, 16, 96, 96);

        pixmap.setColor(new Color(0.07f, 0.09f, 0.12f, 1.0f));
        pixmap.fillRectangle(38, 38, 52, 52);

        Texture texture = new Texture(pixmap);
        pixmap.dispose();
        return texture;
    }

    private void saveSettings(String apiKey, String apiBase, String model) {
        try {
            SpireAgentConfig.saveFromSettings(apiKey, apiBase, model);
            String text = SpireAgentConfig.hasAnyEnvironmentOverride()
                ? "已保存 (环境变量仍优先)。"
                : "已保存。";
            if (statusLabel != null) {
                statusLabel.text = "状态: " + text;
                statusLabel.color = new Color(0.68f, 0.92f, 0.74f, 1.0f);
            }
            queueBubble("SpireAgent: 配置已保存。");
        } catch (IOException e) {
            String text = "保存失败: " + shorten(e.getMessage(), 80);
            if (statusLabel != null) {
                statusLabel.text = "状态: " + text;
                statusLabel.color = new Color(0.96f, 0.60f, 0.55f, 1.0f);
            }
            queueBubble("SpireAgent: " + text);
        }
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private String readClipboardText() {
        try {
            if (Gdx.app == null || Gdx.app.getClipboard() == null) {
                return null;
            }
            String contents = Gdx.app.getClipboard().getContents();
            if (contents == null) {
                return null;
            }
            String trimmed = contents.trim();
            return trimmed.isEmpty() ? null : trimmed;
        } catch (Exception e) {
            LOGGER.warn("[SpireAgent] failed to read clipboard", e);
            return null;
        }
    }

    private void triggerAdvice(final AdviceMode mode) {
        if (AbstractDungeon.player == null) {
            return;
        }
        if (!requestInFlight.compareAndSet(false, true)) {
            queueBubble("SpireAgent: 上一次请求还在进行中。");
            return;
        }
        if (!SpireAgentConfig.hasApiKey()) {
            requestInFlight.set(false);
            queueBubble("SpireAgent: 缺少 API Key，请到 Mods -> SpireAgent 设置里填写。");
            return;
        }

        final GameSnapshot snapshot = collectSnapshotWithRouteRetry(mode);
        queueBubble("SpireAgent: 正在分析当前局面...");
        chatStatus = "AI 正在处理快捷建议...";

        worker.submit(new Runnable() {
            @Override
            public void run() {
                try {
                    String advice = client.requestAdvice(snapshot, mode);
                    lastAdvice = advice;
                    addChat("assistant", "[快捷建议] " + advice);
                    chatStatus = "快捷建议已返回。";
                    AdviceLogWriter.append(mode, snapshot, advice, null);
                    queueBubble(toBubbleSummary(advice));
                } catch (Exception e) {
                    String message = "请求失败: " + shorten(e.getMessage(), 120);
                    addChat("system", message);
                    chatStatus = "快捷建议失败。";
                    AdviceLogWriter.append(mode, snapshot, null, message);
                    queueBubble("SpireAgent: " + shorten(message, 90));
                    LOGGER.error("[SpireAgent] advice request failed", e);
                } finally {
                    requestInFlight.set(false);
                }
            }
        });
    }

    private GameSnapshot collectSnapshotWithRouteRetry(AdviceMode mode) {
        GameSnapshot snapshot = GameStateCollector.collect(mode);
        if (!shouldRetryRouteSnapshot(snapshot)) {
            return snapshot;
        }

        final int maxRetries = 5;
        for (int i = 1; i <= maxRetries; i++) {
            sleepQuietly(70L);
            GameSnapshot retried = GameStateCollector.collect(mode);
            if (!shouldRetryRouteSnapshot(retried)) {
                retried.notes.add("routeRetry=resolved@" + i);
                return retried;
            }
            snapshot = retried;
        }

        if (snapshot != null) {
            snapshot.notes.add("routeRetry=stillEmpty@" + maxRetries);
        }
        return snapshot;
    }

    private boolean shouldRetryRouteSnapshot(GameSnapshot snapshot) {
        if (snapshot == null || snapshot.mapSummary == null) {
            return false;
        }

        boolean mapContext = "MAP".equalsIgnoreCase(snapshot.currentScreen) || snapshot.mapSummary.currentY < 0;
        if (!mapContext) {
            return false;
        }

        boolean noRoutes = snapshot.nextRouteOptions == null || snapshot.nextRouteOptions.isEmpty();
        boolean noBranches = snapshot.mapSummary.branches == null || snapshot.mapSummary.branches.isEmpty();
        return noRoutes && noBranches;
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void queueBubble(String text) {
        queuedBubbleText = text;
    }

    private void flushBubble() {
        if (activeBubble != null && activeBubble.isDone) {
            activeBubble = null;
        }

        String text = queuedBubbleText;
        if (text == null || AbstractDungeon.player == null || AbstractDungeon.effectList == null) {
            return;
        }
        queuedBubbleText = null;
        if (activeBubble != null) {
            activeBubble.isDone = true;
            activeBubble = null;
        }
        activeBubble = new ThoughtBubble(
            AbstractDungeon.player.dialogX,
            AbstractDungeon.player.dialogY,
            BUBBLE_DURATION_SECONDS,
            text,
            true
        );
    }

    private String toBubbleSummary(String advice) {
        if (advice == null || advice.trim().isEmpty()) {
            return "SpireAgent: 模型没有返回内容。";
        }
        String normalized = advice
            .replace("\r", " ")
            .replace("\n", " ")
            .replaceAll("\\s+", " ")
            .trim();
        if (normalized.length() > 48) {
            normalized = normalized.substring(0, 48) + "...";
        }
        return wrapForBubble("SpireAgent: " + normalized, BUBBLE_MAX_LINE_CHARS, BUBBLE_MAX_LINES);
    }

    private String safeSingleLine(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\r", " ").replace("\n", " ").replaceAll("\\s+", " ").trim();
    }

    private boolean isCaretVisible() {
        return (System.currentTimeMillis() / 450L) % 2L == 0L;
    }

    private String tailByChars(String value, int maxChars) {
        if (value == null) {
            return "";
        }
        if (value.length() <= maxChars) {
            return value;
        }
        return "..." + value.substring(value.length() - maxChars);
    }

    private String shorten(String value, int maxChars) {
        if (value == null) {
            return "";
        }
        if (value.length() <= maxChars) {
            return value;
        }
        return value.substring(0, maxChars) + "...";
    }

    private String wrapForBubble(String value, int charsPerLine, int maxLines) {
        if (value == null) {
            return "";
        }
        String cleaned = value.replace("\r", " ").replace("\n", " ").replaceAll("\\s+", " ").trim();
        if (cleaned.isEmpty()) {
            return "";
        }

        StringBuilder out = new StringBuilder();
        int line = 1;
        int currentLineChars = 0;

        for (int i = 0; i < cleaned.length(); i++) {
            char ch = cleaned.charAt(i);
            if (line >= maxLines && currentLineChars >= charsPerLine) {
                out.append("...");
                break;
            }
            if (currentLineChars >= charsPerLine) {
                out.append('\n');
                line++;
                currentLineChars = 0;
                if (line > maxLines) {
                    out.append("...");
                    break;
                }
            }
            out.append(ch);
            currentLineChars++;
        }
        return out.toString();
    }

    private final class InlineChatTextReceiver implements TextReceiver {
        private boolean done;

        private void activate() {
            done = false;
        }

        @Override
        public String getCurrentText() {
            return chatInputBuffer.toString();
        }

        @Override
        public void setText(String text) {
            chatInputBuffer.setLength(0);
            appendToInput(text);
        }

        @Override
        public boolean isDone() {
            return done;
        }

        @Override
        public boolean onKeyDown(int keycode) {
            if (keycode == Input.Keys.ESCAPE) {
                finishInput("输入已取消。", true);
                return true;
            }

            boolean ctrlDown = Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT) || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT);
            if (ctrlDown && keycode == Input.Keys.V) {
                String paste = readClipboardText();
                if (paste != null) {
                    appendToInput(paste.replace("\r", " ").replace("\n", " "));
                }
                return true;
            }
            return false;
        }

        @Override
        public boolean onPushEnter() {
            String message = chatInputBuffer.toString().trim();
            if (message.isEmpty()) {
                chatStatus = "输入为空，未发送。";
                return true;
            }
            // Clear input buffer right after sending so stale text does not remain visible.
            finishInput(null, true);
            submitChatMessage(message);
            return true;
        }

        @Override
        public boolean onPushTab() {
            appendToInput(" ");
            return true;
        }

        @Override
        public boolean onPushBackspace() {
            return false;
        }

        @Override
        public boolean acceptCharacter(char c) {
            return c >= 32 && c != 127;
        }

        @Override
        public int getCharLimit() {
            return CHAT_INPUT_MAX_CHARS;
        }

        private void finishInput(String status, boolean clearBuffer) {
            done = true;
            chatInputMode = false;
            if (clearBuffer) {
                chatInputBuffer.setLength(0);
            }
            if (status != null) {
                chatStatus = status;
            }
            TextInput.stopTextReceiver(this);
        }
    }

    private static final class ChatMessage {
        private final String role;
        private final String content;

        private ChatMessage(String role, String content) {
            this.role = role == null ? "system" : role;
            this.content = content;
        }
    }

    private static final class RenderLine {
        private final String text;
        private final Color color;

        private RenderLine(String text, Color color) {
            this.text = text;
            this.color = color;
        }
    }

    private static final class DaemonThreadFactory implements ThreadFactory {
        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "SpireAgent-Worker");
            thread.setDaemon(true);
            return thread;
        }
    }
}
