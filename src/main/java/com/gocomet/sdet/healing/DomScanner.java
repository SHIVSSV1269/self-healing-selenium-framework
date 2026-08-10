package com.gocomet.sdet.healing;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

import java.util.List;
import java.util.Map;

/**
 * Pulls element fingerprints out of the live page via injected JavaScript.
 *
 * <p>Two entry points: describe one known element (to record a baseline while tests
 * are passing), and scan the page for plausible replacements (when a locator breaks).
 *
 * <p>The scan deliberately returns a compact descriptor rather than raw outerHTML.
 * Handing a whole DOM to a model is both expensive and worse — the signal is in
 * the identifying attributes, not the markup.
 */
public final class DomScanner {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Shared JS helpers. Prepended to both entry points. */
    private static final String HELPERS = """
            function __attrs(el) {
              var keep = ['name','type','placeholder','aria-label','role','title','href','alt',
                          'data-testid','data-test','data-qa','data-container','data-status','value'];
              var out = {};
              keep.forEach(function (k) {
                var v = el.getAttribute && el.getAttribute(k);
                if (v != null && String(v).trim() !== '') { out[k] = String(v).trim().slice(0, 120); }
              });
              return out;
            }
            function __cssPath(el) {
              if (el.id) { return '#' + (window.CSS && CSS.escape ? CSS.escape(el.id) : el.id); }
              var parts = [];
              var node = el;
              while (node && node.nodeType === 1 && node.tagName.toLowerCase() !== 'html') {
                if (node.id) { parts.unshift('#' + (window.CSS && CSS.escape ? CSS.escape(node.id) : node.id)); break; }
                var sel = node.tagName.toLowerCase();
                var parent = node.parentNode;
                if (parent && parent.children) {
                  var sibs = Array.prototype.filter.call(parent.children, function (c) { return c.tagName === node.tagName; });
                  if (sibs.length > 1) { sel += ':nth-of-type(' + (Array.prototype.indexOf.call(sibs, node) + 1) + ')'; }
                }
                parts.unshift(sel);
                node = node.parentElement;
              }
              return parts.join(' > ');
            }
            function __text(el) {
              // textContent, deliberately, NOT innerText.
              //
              // innerText is defined in terms of rendered layout, so browser engines
              // legitimately disagree about it — Chrome and Firefox return different
              // strings for the same <select>. A fingerprint recorded on Chrome then
              // scored 0.69 instead of 0.90 on Firefox purely because of that, which
              // would make baselines non-portable across the Grid's browser nodes.
              // textContent is spec-defined and identical in every engine.
              var t = (el.textContent || '');
              return t.replace(/\\s+/g, ' ').trim().slice(0, 140);
            }
            function __visible(el) {
              var r = el.getBoundingClientRect();
              if (r.width <= 0 || r.height <= 0) { return false; }
              var st = window.getComputedStyle(el);
              return st.visibility !== 'hidden' && st.display !== 'none';
            }
            function __describe(el) {
              return {
                tag: el.tagName.toLowerCase(),
                id: el.id || '',
                classes: (el.className && typeof el.className === 'string')
                          ? el.className.trim().split(/\\s+/).filter(Boolean) : [],
                text: __text(el),
                // Surrounding sentence. This is what rescues elements whose own text is
                // volatile — a bare count span reads "6" today and "2" after a filter,
                // but its parent still reads "Showing N of 6 shipments" in both builds.
                context: el.parentElement ? __text(el.parentElement) : '',
                attrs: __attrs(el),
                css: __cssPath(el),
                visible: __visible(el)
              };
            }
            """;

    private static final String DESCRIBE_ONE = HELPERS + "return __describe(arguments[0]);";

    /**
     * Candidate sweep. Keeps anything interactive or identifiable, drops the invisible,
     * and caps the list so the prompt stays cheap on a large page.
     */
    private static final String SCAN_CANDIDATES = HELPERS + """
            var LIMIT = arguments[0] || 160;
            var nodes = document.querySelectorAll(
              'a,button,input,select,textarea,label,table,tbody,tr,td,th,' +
              'div,span,section,li,h1,h2,h3,h4,p'
            );
            var interactive = {A:1,BUTTON:1,INPUT:1,SELECT:1,TEXTAREA:1,LABEL:1};
            var out = [];
            for (var i = 0; i < nodes.length && out.length < LIMIT; i++) {
              var el = nodes[i];
              var identifiable = el.id || (el.className && String(el.className).trim()) || interactive[el.tagName];
              if (!identifiable) { continue; }
              if (!__visible(el)) { continue; }
              out.push(__describe(el));
            }
            return out;
            """;

    private DomScanner() {
    }

    /** Fingerprint an element we successfully found, so we can recognise it after a refactor. */
    public static ElementDescriptor describe(WebDriver driver, WebElement element) {
        Object raw = ((JavascriptExecutor) driver).executeScript(DESCRIBE_ONE, element);
        return MAPPER.convertValue(raw, ElementDescriptor.class);
    }

    /** Every element on the page that could plausibly be the one we lost. */
    public static List<ElementDescriptor> candidates(WebDriver driver) {
        Object raw = ((JavascriptExecutor) driver).executeScript(SCAN_CANDIDATES, 160);
        return MAPPER.convertValue(raw, MAPPER.getTypeFactory()
                .constructCollectionType(List.class, ElementDescriptor.class));
    }

    @SuppressWarnings("unused")
    private static Map<String, Object> unusedTypeHint() {
        return Map.of();
    }
}
