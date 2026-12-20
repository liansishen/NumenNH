package com.liansishen.numen.api.task;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * {@link Activity} 在事件属性里的写法。
 */
public final class ActivityAttrs {

    public static final String KEY = "shown";
    public static final String ARGS = "shown_args";

    private ActivityAttrs() {}

    public static void put(Map<String, String> attrs, Activity activity) {
        attrs.put(KEY, activity.key());
        if (!activity.args().isEmpty()) {
            attrs.put(
                ARGS,
                String.join(
                    "|",
                    activity.args().stream().map(arg -> arg.replace("\\", "\\\\").replace("|", "\\|")).toList()));
        }
    }

    public static Activity read(Map<String, String> attrs) {
        String key = attrs.get(KEY);
        if (key == null) {
            return null;
        }
        String joined = attrs.get(ARGS);
        List<String> args = new ArrayList<>();
        if (joined != null) {
            StringBuilder arg = new StringBuilder();
            for (int i = 0; i < joined.length(); i++) {
                char c = joined.charAt(i);
                if (c == '\\' && i + 1 < joined.length()) {
                    arg.append(joined.charAt(++i));
                } else if (c == '|') {
                    args.add(arg.toString());
                    arg.setLength(0);
                } else {
                    arg.append(c);
                }
            }
            args.add(arg.toString());
        }
        return new Activity(key, args);
    }
}
