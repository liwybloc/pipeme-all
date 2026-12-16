package me.lilyorb.pipeme.core.transport;

public record Payload(ResourceKind type, Object variant, long amount) {
    public Payload {
        if (type == null || variant == null || amount <= 0)
            throw new IllegalArgumentException("Empty resource payload");
    }

    public Payload withAmount(final long amount) {
        return amount == this.amount ? this : new Payload(this.type, this.variant, amount);
    }
}
