package spireagent.ai;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import spireagent.model.GameSnapshot;

public final class AdvicePromptBuilder {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private AdvicePromptBuilder() {
    }

    public static String systemPrompt(AdviceMode mode) {
        return "You are an elite Slay the Spire coach. "
            + "Give practical and concrete advice, avoid generic tips, and avoid impossible claims. "
            + "Use concise Chinese. "
            + "Prioritize immediate survivability first, then long-term scaling. "
            + "Do not ask user to provide map/screenshot if snapshot already contains mapSummary data. "
            + "Focus mode: " + mode.focus() + ". "
            + "Output exactly 5 sections with these titles: "
            + "1) 当前局面判断, 2) 立即行动, 3) 选牌建议, 4) 路线建议, 5) 牌组收敛。";
    }

    public static String userPrompt(GameSnapshot snapshot, AdviceMode mode) {
        return "请基于以下游戏快照给出建议。\n"
            + "要求：\n"
            + "- 每个 section 最多 3 行\n"
            + "- 给出可执行动作，不要空话\n"
            + "- 如果信息不足，请明确写出关键假设\n"
            + "- 优先回答模式：" + mode.name() + "\n\n"
            + "游戏快照 JSON：\n"
            + GSON.toJson(snapshot);
    }

    public static String chatSystemPrompt() {
        return "你是《杀戮尖塔》实时教练。"
            + "请用中文回答，优先给可执行步骤。"
            + "先保命，再考虑收益和构筑。"
            + "每次回复请尽量控制在 4 行内。"
            + "不要使用 Markdown 符号（如 **、#、-）。"
            + "如果快照里已有 mapSummary，不要要求用户再发地图。"
            + "如果信息不足，要明确写出假设。";
    }

    public static String chatContextPrompt(GameSnapshot snapshot) {
        return "下面是当前实时局势快照 JSON，请基于这个状态回答后续问题：\n"
            + GSON.toJson(snapshot);
    }
}
