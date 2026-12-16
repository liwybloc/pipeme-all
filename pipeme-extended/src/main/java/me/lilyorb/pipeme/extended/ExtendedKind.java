package me.lilyorb.pipeme.extended;

import me.lilyorb.pipeme.core.transport.ResourceKind;
import org.jetbrains.annotations.NotNull;

public record ExtendedKind(int ordinal, String id, String label, String abbreviation) implements ResourceKind {
    public static final ExtendedKind SOURCE = new ExtendedKind(4, "source", "Source", "S");
    public static final ExtendedKind PRESSURE = new ExtendedKind(5, "pressure", "Pressure", "P");
    public static final ExtendedKind HEAT = new ExtendedKind(6, "heat", "Heat", "H");
    public static final ExtendedKind MANA = new ExtendedKind(7, "mana", "Mana", "M");
    @Override
    public String icon() {
        return "pipeme_extended:block/core_" + this.id;
    }
    @Override
    @NotNull
    public String toString() {
        return this.id;
    }
}
