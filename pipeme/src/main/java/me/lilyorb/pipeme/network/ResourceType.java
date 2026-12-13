package me.lilyorb.pipeme.network;

public enum ResourceType implements me.lilyorb.pipeme.core.transport.ResourceKind {
    ITEM("Items","I","items"), ENERGY("Energy","E","energy"), FLUID("Fluids","F","fluids"), CHEMICAL("Gas","G","gas");
    private final String label, abbreviation, wrenchKey;
    ResourceType(final String label, final String abbreviation, final String wrenchKey) {
      this.label = label;
      this.abbreviation = abbreviation;
      this.wrenchKey = wrenchKey;
  }
    @Override
    public String label() {
        return label;
    }
    @Override
    public String abbreviation() {
        return abbreviation;
    }
    @Override
    public String icon() {
        return "pipeme:block/core_" + (this == CHEMICAL ? "gas" : id());
    }
    @Override
    public String wrenchKey() {
        return wrenchKey;
    }
}
