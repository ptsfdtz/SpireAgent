package spireagent.ai;

public enum AdviceMode {
    GENERAL("Current tactical suggestion"),
    CARD_PICK("Card reward pick"),
    ROUTE_AND_DECK("Route and deck convergence");

    private final String focus;

    AdviceMode(String focus) {
        this.focus = focus;
    }

    public String focus() {
        return focus;
    }
}
