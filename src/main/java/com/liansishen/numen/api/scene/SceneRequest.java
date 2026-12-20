package com.liansishen.numen.api.scene;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.liansishen.numen.api.sdk.EntityLabel;

public record SceneRequest(Optional<Target> target, View view, int range) {

    public enum View {

        BEHIND,
        ABOVE,
        EYES;

        public String wire() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public sealed interface Target {

        String wire();

        record Entity(String label) implements Target {

            @Override
            public String wire() {
                return label;
            }
        }

        record Cell(int x, int y, int z) implements Target {

            @Override
            public String wire() {
                return x + " " + y + " " + z;
            }
        }
    }

    public static final View DEFAULT_VIEW = View.BEHIND;
    public static final int MIN_RANGE = 4;
    public static final int MAX_RANGE = 32;
    public static final int DEFAULT_RANGE = 12;

    private static final Pattern CELL = Pattern.compile("(-?\\d{1,9})\\s+(-?\\d{1,9})\\s+(-?\\d{1,9})");

    public SceneRequest {
        if (range < MIN_RANGE || range > MAX_RANGE) {
            throw new IllegalArgumentException(
                "range " + range + " is out of bounds: it must be from " + MIN_RANGE + " to " + MAX_RANGE);
        }
    }

    public static SceneRequest parse(String target, String view, Integer range) {
        return new SceneRequest(parseTarget(target), parseView(view), range == null ? DEFAULT_RANGE : range);
    }

    private static View parseView(String text) {
        if (text == null || text.isBlank()) {
            return DEFAULT_VIEW;
        }
        for (View view : View.values()) {
            if (view.wire().equals(text.strip().toLowerCase(Locale.ROOT))) {
                return view;
            }
        }
        throw new IllegalArgumentException(
            "unknown view '" + text + "': use "
                + Arrays.stream(View.values()).map(View::wire).collect(Collectors.joining(", ")));
    }

    private static Optional<Target> parseTarget(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        String stripped = text.strip();
        if (EntityLabel.valid(stripped)) {
            return Optional.of(new Target.Entity(stripped));
        }
        Matcher cell = CELL.matcher(stripped);
        if (cell.matches()) {
            return Optional.of(new Target.Cell(
                Integer.parseInt(cell.group(1)),
                Integer.parseInt(cell.group(2)),
                Integer.parseInt(cell.group(3))));
        }
        throw new IllegalArgumentException(
            "target '" + text + "' is neither an entity id (like cow@3f9a1c) nor "
                + "coordinates written \"x y z\" (like \"12 64 -30\")");
    }
}
