package me.lilyorb.pipeme.core.transport;

public interface ResourcePort {
    default int extractionChannels(final Payload resource) {
        return 1;
    }
    default int insertionChannels(final Payload resource) {
        return 1;
    }
    default boolean canRouteTo(final ResourcePort destination, final Payload resource, final int channels) {
        return (channels & destination.insertionChannels(resource)) != 0;
    }
    default TransferMode channelMode(Payload payload, int channels, TransferMode fallback) {
        return fallback;
    }
    default void close() {
    }
    boolean valid();
    Object identity();
    default Object handlerIdentity() {
        return this.identity();
    }
    default Object networkIdentity() {
        return null;
    }
    default boolean canInsert() {
        return true;
    }
    default boolean canExtract() {
        return true;
    }
    default double distanceTo(final ResourcePort destination) {
        return 0;
    }
    int slots();
    Payload sample(int slot, long maximum);
    Payload extract(int slot, Payload resource, long maximum, boolean simulate);
    long insert(Payload resource, boolean simulate);
    default long insert(final Payload resource, final boolean simulate, final boolean immediate) {
        return this.insert(resource, simulate);
    }
    default boolean allows(final Payload resource) {
        return true;
    }
}
