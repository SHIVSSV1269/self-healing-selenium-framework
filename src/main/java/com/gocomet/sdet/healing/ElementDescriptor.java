package com.gocomet.sdet.healing;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Map;

/**
 * A structural fingerprint of one element — everything we know about it that is
 * <em>not</em> the locator that found it.
 *
 * <p>This is the whole trick. A locator is a coordinate and coordinates go stale;
 * a fingerprint is a description, and descriptions survive a rename. When
 * {@code #shipment-search} stops resolving, we still know we are looking for an
 * {@code input} with placeholder "Search by container or route" and aria-label
 * "Search shipments" — which is more than enough to find it again.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ElementDescriptor(
        String tag,
        String id,
        List<String> classes,
        String text,
        String context,
        Map<String, String> attrs,
        String css,
        boolean visible) {

    public ElementDescriptor {
        tag = tag == null ? "" : tag.toLowerCase();
        id = id == null ? "" : id;
        classes = classes == null ? List.of() : classes;
        text = text == null ? "" : text;
        context = context == null ? "" : context;
        attrs = attrs == null ? Map.of() : attrs;
        css = css == null ? "" : css;
    }

    public String attr(String name) {
        return attrs.getOrDefault(name, "");
    }

    /** Compact one-liner for prompts and logs — full outerHTML would blow the token budget. */
    public String summarise() {
        StringBuilder sb = new StringBuilder("<").append(tag);
        if (!id.isBlank()) sb.append(" id=\"").append(id).append('"');
        if (!classes.isEmpty()) sb.append(" class=\"").append(String.join(" ", classes)).append('"');
        attrs.forEach((k, v) -> {
            if (!v.isBlank()) sb.append(' ').append(k).append("=\"").append(truncate(v, 60)).append('"');
        });
        sb.append('>');
        if (!text.isBlank()) sb.append(truncate(text, 80));
        return sb.toString();
    }

    static String truncate(String s, int max) {
        if (s == null) return "";
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() <= max ? t : t.substring(0, max) + "…";
    }
}
