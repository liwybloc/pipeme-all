package me.lilyorb.pipeme.core.transport;

import java.util.function.BooleanSupplier;

public final class TransferEngine {
    public interface Destinations {
        int size();
        ResourcePort get(int index);
        default ResourcePort get(
                final int index, final ResourcePort source, final Payload resource, final int channels) {
            return this.get(index);
        }
        default Object revision() {
            return this;
        }
        default long version() {
            return 0;
        }
    }

    public static final class Provider {
        public ResourcePort port;
        public boolean immediate;
        public TransferMode mode = TransferMode.ROUND_ROBIN;
        public long randomState = java.util.concurrent.ThreadLocalRandom.current().nextLong() | 1;
        private int randomIndex(final int bound) {
            long value = this.randomState;
            value ^= value << 13;
            value ^= value >>> 7;
            value ^= value << 17;
            this.randomState = value;
            return (int) Math.floorMod(value, (long) bound);
        }
        public final DestinationSelection selection = new DestinationSelection();
        public Payload held;
        public int heldChannels = 1;
        public Object origin;
        public Object originAccess;
        public long window = Long.MIN_VALUE;
        public long remaining;
        public long allowance;
        public long spent;
        public int sourceCursor;
        public int destinationCursor;
        public int selectedSlot;
        public Payload selected;
        public boolean busy;
        public Runnable changed = () -> {
        };
    }

    public long transfer(final Provider provider, final Destinations destinations, final long tick, final int interval,
            final long rate, final int attempts, final BooleanSupplier connected) {
        if (provider.busy || !connected.getAsBoolean()) return 0;
        provider.busy = true;
        try {
            if (provider.window == Long.MIN_VALUE || tick - provider.window >= interval) {
                provider.window = tick;
                provider.spent = 0;
            }
            provider.remaining = rate - Math.min(rate, provider.spent);
            provider.allowance = rate;
            if (provider.remaining <= 0 || destinations.size() == 0) return 0;
            final ResourcePort source = provider.port;
            if (provider.held != null && source != null && !source.allows(provider.held)) return 0;
            if (provider.held == null) {
                if (source == null || !source.valid()) return 0;
                provider.selected = null;
                final int slots = source.slots();
                for (int scan = 0; scan < Math.min(slots, 8); scan++) {
                    final int slot = Math.floorMod(provider.sourceCursor++, slots);
                    if (!connected.getAsBoolean()) return 0;
                    final Payload sample = source.sample(slot, provider.remaining);
                    if (sample == null || !source.allows(sample) || source.extractionChannels(sample) == 0) continue;
                    provider.selected = sample;
                    provider.selectedSlot = slot;
                    break;
                }
                if (provider.selected == null) return 0;
            }
            final Payload routingPayload = provider.held != null ? provider.held : provider.selected;
            final int routingMask =
                    source.extractionChannels(routingPayload) & (provider.held != null ? provider.heldChannels : 65535);
            if (routingMask == 0) return 0;
            final TransferMode selectedMode = source.channelMode(routingPayload, routingMask, provider.mode);
            provider.selection.begin(destinations, selectedMode);
            long transferred = 0;
            final int candidates = provider.immediate ? Math.min(attempts, destinations.size()) : attempts;
            for (int attempt = 0; attempt < candidates && provider.remaining > 0 && destinations.size() > 0;
                    attempt++) {
                if (!connected.getAsBoolean()) break;
                final ResourcePort destination;
                if (selectedMode == TransferMode.NEAREST || selectedMode == TransferMode.FURTHEST) {
                    destination = provider.selection.next(destinations, source,
                            provider.held != null ? provider.held : provider.selected,
                            source.extractionChannels(provider.held != null ? provider.held : provider.selected)
                                    & (provider.held != null ? provider.heldChannels : 65535),
                            connected);
                    if (destination == null) break;
                } else {
                    final int index = selectedMode == TransferMode.RANDOM
                            ? provider.randomIndex(destinations.size())
                            : Math.floorMod(provider.destinationCursor++, destinations.size());
                    final Payload candidate = provider.held != null ? provider.held : provider.selected;
                    destination = destinations.get(index, source, candidate,
                            source.extractionChannels(candidate)
                                    & (provider.held != null ? provider.heldChannels : 65535));
                }
                if (destination == null || !destination.valid()) continue;
                final Object origin = provider.held == null ? source.identity() : provider.origin;
                final Object originAccess = provider.held == null ? source.handlerIdentity() : provider.originAccess;
                if ((origin != null && origin.equals(destination.identity()))
                        || (originAccess != null && originAccess == destination.handlerIdentity()))
                    continue;
                Payload cargo = provider.held != null ? provider.held : provider.selected;
                if (cargo == null || !destination.allows(cargo)) continue;
                final int channels =
                        source.extractionChannels(cargo) & (provider.held == null ? 65535 : provider.heldChannels);
                if (!source.canRouteTo(destination, cargo, channels)) continue;
                cargo = cargo.withAmount(Math.min(cargo.amount(), provider.remaining));
                final long accepted = clamp(destination.insert(cargo, true, provider.immediate), cargo.amount());
                if (!connected.getAsBoolean()) {
                    provider.selection.defer(destination);
                    break;
                }
                if (accepted == 0 || !destination.valid()) continue;
                if (provider.held == null) {
                    if (!source.valid()) break;
                    final Payload simulated = source.extract(provider.selectedSlot, cargo, accepted, true);
                    if (!connected.getAsBoolean()) {
                        provider.selection.defer(destination);
                        break;
                    }
                    if (simulated == null || !source.valid()) continue;
                    final long amount = Math.min(accepted, simulated.amount());

                    provider.origin = source.identity();
                    provider.originAccess = source.handlerIdentity();
                    provider.heldChannels = channels;
                    provider.held = source.extract(provider.selectedSlot, cargo, amount, false);
                    provider.changed.run();
                    if (provider.held == null) {
                        provider.originAccess = null;
                        provider.selection.reset();
                        break;
                    }
                }
                if (!connected.getAsBoolean()) {
                    provider.selection.defer(destination);
                    break;
                }
                if (!destination.valid()) break;
                final Payload actual = provider.held.withAmount(
                        Math.min(provider.held.amount(), Math.min(accepted, provider.remaining)));
                if (!destination.allows(actual)
                        || !source.canRouteTo(
                                destination, actual, provider.heldChannels & source.extractionChannels(actual)))
                    continue;
                final long inserted = clamp(destination.insert(actual, false, provider.immediate), actual.amount());
                if (inserted == 0) continue;
                provider.remaining -= inserted;
                provider.spent += inserted;
                transferred += inserted;
                final long remainder = provider.held.amount() - inserted;
                provider.held = remainder == 0 ? null : provider.held.withAmount(remainder);
                provider.changed.run();
                if (provider.held == null) {
                    provider.originAccess = null;
                    provider.selection.reset();
                    break;
                }
            }
            return transferred;
        } finally {
            provider.busy = false;
        }
    }

    private static long clamp(final long value, final long maximum) {
        if (value < 0 || value > maximum)
            throw new IllegalStateException("Resource handler violated quantity contract");
        return value;
    }
}
