package me.lilyorb.pipeme.core.transport;

import java.util.function.BooleanSupplier;

public final class DestinationSelection {
    private Object revision;
    private long version;
    private int size;
    private TransferMode mode;
    private int scan;
    private ResourcePort best;
    private ResourcePort deferred;
    private double bestDistance;
    private int bestIndex;
    private double afterDistance;
    private int afterIndex = -1;
    private boolean scanning;

    public void begin(final TransferEngine.Destinations destinations, final TransferMode mode) {
        if (this.revision != destinations.revision() || this.version != destinations.version()
                || this.size != destinations.size() || this.mode != mode)
            this.reset();
        this.revision = destinations.revision();
        this.version = destinations.version();
        this.size = destinations.size();
        this.mode = mode;
    }

    public void reset() {
        this.scanning = false;
        this.best = null;
        this.deferred = null;
        this.afterIndex = -1;
    }

    public void defer(final ResourcePort destination) {
        this.deferred = destination;
    }

    public ResourcePort next(final TransferEngine.Destinations destinations, final ResourcePort source,
            final BooleanSupplier connected) {
        return this.next(destinations, source, null, 65535, connected);
    }
    public ResourcePort next(final TransferEngine.Destinations destinations, final ResourcePort source,
            final Payload payload, final int channels, final BooleanSupplier connected) {
        if (this.deferred != null) {
            final ResourcePort destination = this.deferred;
            this.deferred = null;
            return destination;
        }
        if (!this.scanning) {
            this.scan = 0;
            this.best = null;
            this.scanning = true;
        }
        while (this.scan < this.size) {
            if (!connected.getAsBoolean()) return null;
            final int index = this.scan++;
            final ResourcePort candidate =
                    payload == null ? destinations.get(index) : destinations.get(index, source, payload, channels);
            if (candidate == null || !candidate.valid()) continue;
            final double distance = source == null ? 0 : source.distanceTo(candidate);
            if (Double.isNaN(distance)) continue;
            final int after =
                    Double.compare(distance, this.afterDistance) * (this.mode == TransferMode.FURTHEST ? -1 : 1);
            if (this.afterIndex >= 0 && (after < 0 || after == 0 && index <= this.afterIndex)) continue;
            final int comparison =
                    Double.compare(distance, this.bestDistance) * (this.mode == TransferMode.FURTHEST ? -1 : 1);
            if (this.best == null || comparison < 0 || comparison == 0 && index < this.bestIndex) {
                this.best = candidate;
                this.bestDistance = distance;
                this.bestIndex = index;
            }
        }
        this.scanning = false;
        if (this.best != null) {
            this.afterIndex = this.bestIndex;
            this.afterDistance = this.bestDistance;
        } else
            this.afterIndex = -1;
        final ResourcePort result = this.best;
        this.best = null;
        return result;
    }
}
