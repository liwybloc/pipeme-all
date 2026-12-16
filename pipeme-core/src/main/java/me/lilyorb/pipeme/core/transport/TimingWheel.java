package me.lilyorb.pipeme.core.transport;

import java.util.function.Consumer;

public final class TimingWheel<T extends TimingWheel.Task> {
    public static class Task {
        private long due;
        private boolean scheduled;
        private Task next;
        private Task previous;
        private int bucket;
        private long generation;
        public boolean valid = true;
    }

    private final Task[] heads = new Task[256];
    private final Task[] tails = new Task[256];
    private final long[] generations = new long[256];
    private Task readyHead;
    private Task readyTail;
    private long tick = Long.MIN_VALUE;

    public void schedule(final T task, final long due) {
        final Task state = task;
        if (!state.valid || state.scheduled) return;
        state.scheduled = true;
        state.due = Math.max(this.tick + 1, due);
        final int bucket = (int) state.due & 255;
        state.bucket = bucket;
        state.generation = this.generations[bucket];
        state.next = null;
        state.previous = this.tails[bucket];
        if (state.previous == null)
            this.heads[bucket] = state;
        else
            state.previous.next = state;
        this.tails[bucket] = state;
    }

    public void wake(final T task, final long due) {
        final Task state = task;
        if (!state.valid) return;
        if (state.scheduled) {
            if (state.due <= due) return;
            this.unlink(state);
        }
        this.schedule(task, due);
    }

    public void cancel(final T task) {
        final Task state = task;
        if (state.scheduled) this.unlink(state);
        state.valid = false;
    }

    private void unlink(final Task state) {
        final boolean ready = state.generation != this.generations[state.bucket];
        if (state.previous != null)
            state.previous.next = state.next;
        else if (ready)
            this.readyHead = state.next;
        else
            this.heads[state.bucket] = state.next;
        if (state.next != null)
            state.next.previous = state.previous;
        else if (ready)
            this.readyTail = state.previous;
        else
            this.tails[state.bucket] = state.previous;
        state.next = state.previous = null;
        state.scheduled = false;
    }

    @SuppressWarnings("unchecked")
    public int run(final long now, final int quota, final long deadline, final Consumer<T> action) {
        if (this.tick != now) {
            this.tick = now;
            final int bucket = (int) now & 255;
            if (this.heads[bucket] != null) {
                this.heads[bucket].previous = this.readyTail;
                if (this.readyTail == null)
                    this.readyHead = this.heads[bucket];
                else
                    this.readyTail.next = this.heads[bucket];
                this.readyTail = this.tails[bucket];
                this.heads[bucket] = this.tails[bucket] = null;
                this.generations[bucket]++;
            }
        }
        int work = 0;
        while (this.readyHead != null && work < quota && System.nanoTime() < deadline) {
            final Task state = this.readyHead;
            this.unlink(state);
            if (state.valid) {
                if (state.due <= now)
                    action.accept((T) state);
                else
                    this.schedule((T) state, state.due);
            }
            work++;
        }
        return work;
    }
}
