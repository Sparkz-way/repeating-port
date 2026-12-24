package port.repeating;

import java.util.Arrays;

/** Everything recorded in one game tick. */
public record Frame(int held, int[] clicks, float yaw, float pitch, int slot, double x, double y, double z) {
    public static final int KEYS = 11;

    public Frame withSlot(int newSlot) {
        return new Frame(held, clicks, yaw, pitch, newSlot, x, y, z);
    }

    public String serialize() {
        StringBuilder out = new StringBuilder().append(held);
        for (int c : clicks) out.append(' ').append(c);
        return out.append(' ').append(yaw).append(' ').append(pitch).append(' ').append(slot)
                .append(' ').append(x).append(' ').append(y).append(' ').append(z).toString();
    }

    public static Frame parse(String line) {
        String[] p = line.trim().split(" ");
        if (p.length != KEYS + 7) throw new IllegalArgumentException("bad line");
        int[] clicks = new int[KEYS];
        for (int i = 0; i < KEYS; i++) clicks[i] = Math.max(0, Math.min(20, Integer.parseInt(p[1 + i])));
        int n = 1 + KEYS;
        int slot = Integer.parseInt(p[n + 2]);
        if (slot < 0 || slot > 8) throw new IllegalArgumentException("bad slot");
        return new Frame(Integer.parseInt(p[0]), clicks, Float.parseFloat(p[n]), Float.parseFloat(p[n + 1]), slot,
                Double.parseDouble(p[n + 3]), Double.parseDouble(p[n + 4]), Double.parseDouble(p[n + 5]));
    }

    @Override
    public String toString() {
        return held + " " + Arrays.toString(clicks);
    }
}
