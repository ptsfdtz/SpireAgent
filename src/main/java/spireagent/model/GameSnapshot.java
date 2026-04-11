package spireagent.model;

import java.util.ArrayList;
import java.util.List;

public final class GameSnapshot {
    public long unixTimeSeconds;
    public String adviceMode = "UNKNOWN";
    public String dungeonId = "UNKNOWN";
    public int act;
    public int floor;
    public String currentScreen = "UNKNOWN";
    public MapSummary mapSummary = new MapSummary();
    public PlayerState player = new PlayerState();
    public List<MonsterState> monsters = new ArrayList<MonsterState>();
    public List<CardOption> cardRewardOptions = new ArrayList<CardOption>();
    public List<RouteOption> nextRouteOptions = new ArrayList<RouteOption>();
    public List<String> notes = new ArrayList<String>();

    public static final class PlayerState {
        public String characterClass = "UNKNOWN";
        public int currentHp;
        public int maxHp;
        public int block;
        public int gold;
        public int ascensionLevel;
        public int energyPerTurn;
        public int deckSize;
        public List<DeckCard> deck = new ArrayList<DeckCard>();
        public List<RelicState> relics = new ArrayList<RelicState>();
        public List<PotionState> potions = new ArrayList<PotionState>();
    }

    public static final class DeckCard {
        public String id = "UNKNOWN";
        public String name = "UNKNOWN";
        public String type = "UNKNOWN";
        public int cost = -1;
        public int upgrades;
    }

    public static final class RelicState {
        public String id = "UNKNOWN";
        public String name = "UNKNOWN";
    }

    public static final class PotionState {
        public String id = "UNKNOWN";
        public String name = "UNKNOWN";
    }

    public static final class MonsterState {
        public String id = "UNKNOWN";
        public String name = "UNKNOWN";
        public int currentHp;
        public int maxHp;
        public int block;
        public String intent = "UNKNOWN";
    }

    public static final class CardOption {
        public String id = "UNKNOWN";
        public String name = "UNKNOWN";
        public String type = "UNKNOWN";
        public int cost = -1;
        public int upgrades;
    }

    public static final class RouteOption {
        public int fromX;
        public int fromY;
        public int toX;
        public int toY;
        public String roomType = "UNKNOWN";
        public boolean hasEmeraldKey;
    }

    public static final class MapSummary {
        public boolean available;
        public int currentX = -1;
        public int currentY = -1;
        public int remainingRows;
        public int horizonRows = 6;
        public List<MapBranchSummary> branches = new ArrayList<MapBranchSummary>();
    }

    public static final class MapBranchSummary {
        public int toX;
        public int toY;
        public String nextRoomType = "UNKNOWN";
        public int reachableNodes;
        public int monsterCount;
        public int eliteCount;
        public int restCount;
        public int shopCount;
        public int eventCount;
        public int treasureCount;
        public int unknownCount;
        public String samplePath = "";
    }
}
