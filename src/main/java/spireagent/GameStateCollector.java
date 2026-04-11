package spireagent;

import com.megacrit.cardcrawl.cards.AbstractCard;
import com.megacrit.cardcrawl.characters.AbstractPlayer;
import com.megacrit.cardcrawl.dungeons.AbstractDungeon;
import com.megacrit.cardcrawl.map.MapEdge;
import com.megacrit.cardcrawl.map.MapRoomNode;
import com.megacrit.cardcrawl.monsters.AbstractMonster;
import com.megacrit.cardcrawl.potions.AbstractPotion;
import com.megacrit.cardcrawl.relics.AbstractRelic;
import com.megacrit.cardcrawl.rewards.RewardItem;
import spireagent.ai.AdviceMode;
import spireagent.model.GameSnapshot;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

public final class GameStateCollector {
    private static final int MAP_HORIZON_ROWS = 6;

    private GameStateCollector() {
    }

    public static GameSnapshot collect(AdviceMode mode) {
        GameSnapshot snapshot = new GameSnapshot();
        snapshot.unixTimeSeconds = System.currentTimeMillis() / 1000L;
        snapshot.adviceMode = mode.name();
        snapshot.act = AbstractDungeon.actNum;
        snapshot.floor = AbstractDungeon.floorNum;
        snapshot.currentScreen = String.valueOf(AbstractDungeon.screen);
        if (AbstractDungeon.id != null) {
            snapshot.dungeonId = AbstractDungeon.id;
        }

        collectPlayer(snapshot);
        collectMonsters(snapshot);
        collectCardRewards(snapshot);
        collectRouteOptions(snapshot);
        collectMapSummary(snapshot);
        return snapshot;
    }

    private static void collectPlayer(GameSnapshot snapshot) {
        try {
            AbstractPlayer player = AbstractDungeon.player;
            if (player == null) {
                snapshot.notes.add("Player is null.");
                return;
            }

            snapshot.player.characterClass = player.chosenClass == null ? "UNKNOWN" : player.chosenClass.name();
            snapshot.player.currentHp = player.currentHealth;
            snapshot.player.maxHp = player.maxHealth;
            snapshot.player.block = player.currentBlock;
            snapshot.player.gold = player.gold;
            snapshot.player.ascensionLevel = AbstractDungeon.ascensionLevel;
            snapshot.player.energyPerTurn = player.energy == null ? 0 : player.energy.energyMaster;

            for (AbstractCard card : player.masterDeck.group) {
                GameSnapshot.DeckCard cardState = new GameSnapshot.DeckCard();
                cardState.id = card.cardID;
                cardState.name = card.name;
                cardState.type = card.type.name();
                cardState.cost = card.cost;
                cardState.upgrades = card.timesUpgraded;
                snapshot.player.deck.add(cardState);
            }
            snapshot.player.deckSize = snapshot.player.deck.size();

            for (AbstractRelic relic : player.relics) {
                GameSnapshot.RelicState relicState = new GameSnapshot.RelicState();
                relicState.id = relic.relicId;
                relicState.name = relic.name;
                snapshot.player.relics.add(relicState);
            }

            for (AbstractPotion potion : player.potions) {
                if (potion == null) {
                    continue;
                }
                GameSnapshot.PotionState potionState = new GameSnapshot.PotionState();
                potionState.id = potion.ID;
                potionState.name = potion.name;
                snapshot.player.potions.add(potionState);
            }
        } catch (Exception e) {
            snapshot.notes.add("collectPlayer failed: " + e.getMessage());
        }
    }

    private static void collectMonsters(GameSnapshot snapshot) {
        try {
            if (AbstractDungeon.getMonsters() == null || AbstractDungeon.getMonsters().monsters == null) {
                return;
            }
            for (AbstractMonster monster : AbstractDungeon.getMonsters().monsters) {
                if (monster == null || monster.isDeadOrEscaped()) {
                    continue;
                }
                GameSnapshot.MonsterState state = new GameSnapshot.MonsterState();
                state.id = monster.id;
                state.name = monster.name;
                state.currentHp = monster.currentHealth;
                state.maxHp = monster.maxHealth;
                state.block = monster.currentBlock;
                state.intent = monster.intent == null ? "UNKNOWN" : monster.intent.name();
                snapshot.monsters.add(state);
            }
        } catch (Exception e) {
            snapshot.notes.add("collectMonsters failed: " + e.getMessage());
        }
    }

    private static void collectCardRewards(GameSnapshot snapshot) {
        try {
            if (AbstractDungeon.combatRewardScreen == null || AbstractDungeon.combatRewardScreen.rewards == null) {
                return;
            }
            for (RewardItem reward : AbstractDungeon.combatRewardScreen.rewards) {
                if (reward == null || reward.type != RewardItem.RewardType.CARD || reward.cards == null) {
                    continue;
                }
                for (AbstractCard card : reward.cards) {
                    GameSnapshot.CardOption option = new GameSnapshot.CardOption();
                    option.id = card.cardID;
                    option.name = card.name;
                    option.type = card.type.name();
                    option.cost = card.cost;
                    option.upgrades = card.timesUpgraded;
                    snapshot.cardRewardOptions.add(option);
                }
            }
        } catch (Exception e) {
            snapshot.notes.add("collectCardRewards failed: " + e.getMessage());
        }
    }

    private static void collectRouteOptions(GameSnapshot snapshot) {
        try {
            MapRoomNode current = AbstractDungeon.getCurrMapNode();
            if (current == null || current.getEdges() == null || AbstractDungeon.map == null) {
                return;
            }

            for (MapEdge edge : current.getEdges()) {
                GameSnapshot.RouteOption option = new GameSnapshot.RouteOption();
                option.fromX = current.x;
                option.fromY = current.y;
                option.toX = edge.dstX;
                option.toY = edge.dstY;

                MapRoomNode next = getMapNode(edge.dstX, edge.dstY);
                if (next == null) {
                    option.roomType = "UNKNOWN";
                } else {
                    if (next.getRoom() != null) {
                        option.roomType = next.getRoom().getClass().getSimpleName();
                    }
                    option.hasEmeraldKey = next.hasEmeraldKey;
                }
                snapshot.nextRouteOptions.add(option);
            }
        } catch (Exception e) {
            snapshot.notes.add("collectRouteOptions failed: " + e.getMessage());
        }
    }

    private static void collectMapSummary(GameSnapshot snapshot) {
        try {
            MapRoomNode current = AbstractDungeon.getCurrMapNode();
            if (current == null || AbstractDungeon.map == null || current.getEdges() == null) {
                snapshot.mapSummary.available = false;
                return;
            }

            snapshot.mapSummary.available = true;
            snapshot.mapSummary.currentX = current.x;
            snapshot.mapSummary.currentY = current.y;
            snapshot.mapSummary.horizonRows = MAP_HORIZON_ROWS;
            snapshot.mapSummary.remainingRows = Math.max(0, AbstractDungeon.map.size() - (current.y + 1));

            for (MapEdge edge : current.getEdges()) {
                MapRoomNode next = getMapNode(edge.dstX, edge.dstY);
                if (next == null) {
                    continue;
                }

                GameSnapshot.MapBranchSummary branch = new GameSnapshot.MapBranchSummary();
                branch.toX = edge.dstX;
                branch.toY = edge.dstY;
                branch.nextRoomType = roomTypeName(next);

                Set<MapRoomNode> reachable = new HashSet<MapRoomNode>();
                collectReachable(next, 0, MAP_HORIZON_ROWS, reachable);
                branch.reachableNodes = reachable.size();

                for (MapRoomNode node : reachable) {
                    String type = roomTypeName(node);
                    if ("MONSTER".equals(type)) {
                        branch.monsterCount++;
                    } else if ("ELITE".equals(type)) {
                        branch.eliteCount++;
                    } else if ("REST".equals(type)) {
                        branch.restCount++;
                    } else if ("SHOP".equals(type)) {
                        branch.shopCount++;
                    } else if ("EVENT".equals(type)) {
                        branch.eventCount++;
                    } else if ("TREASURE".equals(type)) {
                        branch.treasureCount++;
                    } else {
                        branch.unknownCount++;
                    }
                }

                branch.samplePath = buildSamplePath(next, MAP_HORIZON_ROWS);
                snapshot.mapSummary.branches.add(branch);
            }
        } catch (Exception e) {
            snapshot.mapSummary.available = false;
            snapshot.notes.add("collectMapSummary failed: " + e.getMessage());
        }
    }

    private static void collectReachable(MapRoomNode node, int depth, int horizon, Set<MapRoomNode> out) {
        if (node == null || depth > horizon || out.contains(node)) {
            return;
        }
        out.add(node);
        if (depth == horizon || node.getEdges() == null) {
            return;
        }
        for (MapEdge edge : node.getEdges()) {
            MapRoomNode next = getMapNode(edge.dstX, edge.dstY);
            collectReachable(next, depth + 1, horizon, out);
        }
    }

    private static String buildSamplePath(MapRoomNode start, int maxSteps) {
        if (start == null) {
            return "";
        }
        StringBuilder path = new StringBuilder();
        MapRoomNode current = start;
        int steps = 0;
        while (current != null && steps < maxSteps) {
            if (path.length() > 0) {
                path.append(" -> ");
            }
            path.append(roomTypeName(current));
            if (current.getEdges() == null || current.getEdges().isEmpty()) {
                break;
            }
            MapEdge edge = current.getEdges().get(0);
            current = getMapNode(edge.dstX, edge.dstY);
            steps++;
        }
        return path.toString();
    }

    private static String roomTypeName(MapRoomNode node) {
        if (node == null || node.getRoom() == null) {
            return "UNKNOWN";
        }
        String name = node.getRoom().getClass().getSimpleName();
        if (name.contains("MonsterRoomElite")) {
            return "ELITE";
        }
        if (name.contains("MonsterRoom")) {
            return "MONSTER";
        }
        if (name.contains("RestRoom")) {
            return "REST";
        }
        if (name.contains("ShopRoom")) {
            return "SHOP";
        }
        if (name.contains("EventRoom")) {
            return "EVENT";
        }
        if (name.contains("TreasureRoom")) {
            return "TREASURE";
        }
        return name.toUpperCase();
    }

    private static MapRoomNode getMapNode(int x, int y) {
        if (AbstractDungeon.map == null || y < 0 || y >= AbstractDungeon.map.size()) {
            return null;
        }
        ArrayList<MapRoomNode> row = AbstractDungeon.map.get(y);
        if (row == null || x < 0 || x >= row.size()) {
            return null;
        }
        return row.get(x);
    }
}
