package com.example.isekai_life.profession;

public enum RunesmithTalent implements ProfessionTalent {
    INSIGHT("insight", 1, 0, 1, null),
    STUDY("study", 1, 1, 0, INSIGHT),
    COPY("copy", 2, 1, 2, INSIGHT),
    REMOVE("remove", 3, 2, 2, COPY);

    private final String id;
    private final int cost, column, row;
    private final RunesmithTalent parent;

    RunesmithTalent(String id, int cost, int column, int row, RunesmithTalent parent) {
        this.id = "rune_" + id;
        this.cost = cost;
        this.column = column;
        this.row = row;
        this.parent = parent;
    }
    public String id() { return id; }
    public int cost() { return cost; }
    public int column() { return column; }
    public int row() { return row; }
    public String requiredId() { return parent == null ? null : parent.id; }
    public String nameKey() { return "isekai.talent." + id; }
    public String descKey() { return nameKey() + ".desc"; }
    public String iconPath() { return "textures/gui/" + id + ".png"; }
}
