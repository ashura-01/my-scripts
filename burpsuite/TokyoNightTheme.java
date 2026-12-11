import burp.api.montoya.BurpExtension;
import burp.api.montoya.MontoyaApi;
import burp.api.montoya.logging.Logging;

import javax.swing.*;
import javax.swing.plaf.ColorUIResource;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;

/**
 * Tokyo Night theme for Burp Suite (2026.x).
 *
 * v3: uses the REAL "Colors.*" keys read back from a live Burp instance
 * (via the diagnostic dump this extension itself logs) instead of guesses.
 * Covers every category found in that dump:
 *   - Colors.ui.background.1-10   (general chrome backgrounds)
 *   - Colors.ui.editor.message.*  (the HTTP request/response editor)
 *   - Colors.ui.editor.java.*     (extension/Bambda editor syntax colors)
 *   - Colors.ui.icon.*            (icon tinting)
 *   - Colors.ui.text.*            (label/body text roles)
 *   - Colors.ui.issue.*           (Scanner severity badges)
 *   - Colors.ui.status.*          (issue status badges)
 *   - Colors.ui.target.method.*   (HTTP verb badges in Target/site map)
 *   - Colors.ui.groups.*          (Repeater tab colour tags, 15 slots)
 *
 * Deliberately NOT touched:
 *   - Colors.palette.*  (raw design-system source values; nothing on
 *     screen reads these directly once Colors.ui.* has been baked, so
 *     overriding them has no visible effect and risks interfering with
 *     Burp's own internal derivation on reset/theme-switch)
 *   - Colors.ui.highlight.*  (the 9 user-assignable request/response
 *     "highlight colour" tags in Proxy/Target). These are meant to stay
 *     the same fixed, recognisable swatches regardless of theme so a
 *     tag someone applies still looks the same later — Burp itself
 *     doesn't theme these either.
 *   - Colors.brand.*  (Burp/PortSwigger's own brand identity colours).
 *
 * Standard Swing keys are still handled too (buttons, panels, scrollbars,
 * etc.) exactly as before, and FlatLaf's own reflective hook is skipped
 * entirely since Burp 2026.x's extension classloader doesn't expose it
 * (confirmed ClassNotFoundException) — SwingUtilities.updateComponentTreeUI
 * does the same job of forcing components to re-read the new values.
 */
public class TokyoNightTheme implements BurpExtension
{
    // Tokyo Night palette (https://github.com/folke/tokyonight.nvim)
    private static final Color BG          = new Color(0x1a1b26);
    private static final Color BG_DARK     = new Color(0x16161e);
    private static final Color BG_HIGHLIGHT= new Color(0x292e42);
    private static final Color TERM_BLACK  = new Color(0x414868);
    private static final Color FG          = new Color(0xc0caf5);
    private static final Color FG_DARK     = new Color(0xa9b1d6);
    private static final Color FG_GUTTER   = new Color(0x3b4261);
    private static final Color DARK3       = new Color(0x545c7e);
    private static final Color COMMENT     = new Color(0x565f89);
    private static final Color BLUE        = new Color(0x7aa2f7);
    private static final Color CYAN        = new Color(0x7dcfff);
    private static final Color BLUE5       = new Color(0x89ddff);
    private static final Color MAGENTA     = new Color(0xbb9af7);
    private static final Color ORANGE      = new Color(0xff9e64);
    private static final Color YELLOW      = new Color(0xe0af68);
    private static final Color GREEN       = new Color(0x9ece6a);
    private static final Color RED         = new Color(0xf7768e);

    private Logging logging;

    @Override
    public void initialize(MontoyaApi api)
    {
        api.extension().setName("Tokyo Night Theme");
        logging = api.logging();

        SwingUtilities.invokeLater(this::applyTheme);
    }

    private void applyTheme()
    {
        Map<String, Color> colors = buildPalette();
        for (Map.Entry<String, Color> entry : colors.entrySet())
        {
            UIManager.put(entry.getKey(), new ColorUIResource(entry.getValue()));
        }

        Map<String, Color> burpColors = buildBurpThemeColors();
        int applied = 0;
        for (Map.Entry<String, Color> entry : burpColors.entrySet())
        {
            UIManager.put(entry.getKey(), new ColorUIResource(entry.getValue()));
            applied++;
        }

        // Root cause #1 (confirmed via the click-inspector): several
        // components read the RAW Colors.palette.* values directly
        // instead of the derived Colors.ui.* keys, so palette.* has to be
        // overridden too or those components fall straight back to
        // Burp's stock colors no matter what Colors.ui.* says.
        Map<String, Color> paletteColors = buildBurpPaletteColors();
        for (Map.Entry<String, Color> entry : paletteColors.entrySet())
        {
            UIManager.put(entry.getKey(), new ColorUIResource(entry.getValue()));
            applied++;
        }

        // Root cause #2 (also confirmed via the click-inspector): the
        // main suite tab strip, the Repeater/message tool tab row, and
        // the Pretty/Raw/Hex row each read their own narrower
        // "TabbedPane.<context>.background" key rather than the generic
        // "TabbedPane.background" we already set.
        Map<String, Color> tabColors = new LinkedHashMap<>();
        tabColors.put("TabbedPane.suite.background", BG_DARK);
        tabColors.put("TabbedPane.rr.background", BG_DARK);
        tabColors.put("TabbedPane.rr.selectedBackground", BG_HIGHLIGHT);
        tabColors.put("TabbedPane.message.background", BG_DARK);
        tabColors.put("TabbedPane.message.selectedBackground", BG_HIGHLIGHT);
        tabColors.put("TabbedPane.lozenge.background", BG_HIGHLIGHT);
        tabColors.put("TabbedPane.lozenge.tabSeparatorColor", FG_GUTTER);
        for (Map.Entry<String, Color> entry : tabColors.entrySet())
        {
            UIManager.put(entry.getKey(), new ColorUIResource(entry.getValue()));
            applied++;
        }

        dumpBurpColorKeys();

        refreshAllWindows();

        installInspector();

        logging.logToOutput("Tokyo Night applied. " + colors.size() +
            " standard keys, " + applied + " Burp Colors.* keys overridden. " +
            "Ctrl+Shift+Click anything to identify exactly what's painting it.");
    }

    /**
     * Debug tool: Ctrl+Shift+Click any pixel in Burp and this logs the
     * real Swing component class under the cursor (and a few ancestors),
     * each one's actual current background color, and any UIManager key
     * whose value matches that color — so instead of guessing a key name,
     * we get a definitive answer about what's painting a given bar/panel
     * and whether it's themeable at all (no matching key = hardcoded).
     */
    private void installInspector()
    {
        Toolkit.getDefaultToolkit().addAWTEventListener(event ->
        {
            if (!(event instanceof MouseEvent)) return;
            MouseEvent me = (MouseEvent) event;
            if (me.getID() != MouseEvent.MOUSE_PRESSED) return;
            if (!(me.isControlDown() && me.isShiftDown())) return;

            Component source = (Component) me.getSource();
            Point screenPoint = source.getLocationOnScreen();
            screenPoint.translate(me.getX(), me.getY());

            logging.logToOutput("==== Inspector click at screen " + screenPoint + " ====");

            Component deepest = findDeepestAt(screenPoint);
            if (deepest == null)
            {
                logging.logToOutput("(couldn't resolve a component at that point)");
                return;
            }

            Component c = deepest;
            int depth = 0;
            while (c != null && depth < 8)
            {
                Color bg = null;
                try { bg = c.getBackground(); } catch (Throwable ignored) {}

                String hex = (bg != null) ? toHex(bg) : "null";
                String matches = (bg != null) ? findMatchingKeys(bg) : "";

                logging.logToOutput(String.format("  [%d] %s  bg=%s%s",
                    depth, c.getClass().getName(), hex,
                    matches.isEmpty() ? "  (no UIManager key matches this color)" : "  matches: " + matches));

                c = c.getParent();
                depth++;
            }
            logging.logToOutput("==== end ====");
        }, AWTEvent.MOUSE_EVENT_MASK);
    }

    private Component findDeepestAt(Point screenPoint)
    {
        for (Window window : Window.getWindows())
        {
            if (!window.isShowing()) continue;
            Point windowLoc = window.getLocationOnScreen();
            int relX = screenPoint.x - windowLoc.x;
            int relY = screenPoint.y - windowLoc.y;
            if (relX < 0 || relY < 0 || relX >= window.getWidth() || relY >= window.getHeight()) continue;

            Component deepest = SwingUtilities.getDeepestComponentAt(window, relX, relY);
            if (deepest != null) return deepest;
        }
        return null;
    }

    private String findMatchingKeys(Color target)
    {
        StringBuilder sb = new StringBuilder();
        UIDefaults defaults = UIManager.getDefaults();
        for (Object key : defaults.keySet())
        {
            Object value = defaults.get(key);
            if (value instanceof Color && ((Color) value).getRGB() == target.getRGB())
            {
                if (sb.length() > 0) sb.append(", ");
                sb.append(key);
            }
        }
        return sb.toString();
    }

    /**
     * Real Burp "Colors.*" keys (confirmed from a live dump), mapped onto
     * Tokyo Night equivalents by semantic role.
     */
    private Map<String, Color> buildBurpThemeColors()
    {
        Map<String, Color> c = new LinkedHashMap<>();

        // General chrome backgrounds
        c.put("Colors.ui.background.1", BG);
        c.put("Colors.ui.background.2", BG_DARK);
        c.put("Colors.ui.background.3", BG_HIGHLIGHT);
        c.put("Colors.ui.background.4", TERM_BLACK);
        // tiers 5-10 are tinted-dark variants (info/error/tertiary/hint
        // backgrounds) — a single consistent dark highlight tone keeps
        // panels/badges legible without fighting the main palette.
        c.put("Colors.ui.background.5", BG_HIGHLIGHT);
        c.put("Colors.ui.background.6", BG_HIGHLIGHT);
        c.put("Colors.ui.background.7", BG_HIGHLIGHT);
        c.put("Colors.ui.background.8", BG_HIGHLIGHT);
        c.put("Colors.ui.background.9", BG_HIGHLIGHT);
        c.put("Colors.ui.background.10", BG_HIGHLIGHT);

        // HTTP message editor (Repeater/Proxy/Intruder request+response view)
        c.put("Colors.ui.editor.message.background", BG);
        c.put("Colors.ui.editor.message.currentLineBackground", BG_HIGHLIGHT);
        c.put("Colors.ui.editor.message.nestedLanguageBackground", BG_DARK);
        c.put("Colors.ui.editor.message.lozengeBackground", BG_HIGHLIGHT);
        c.put("Colors.ui.editor.message.lozengeText", FG);
        c.put("Colors.ui.editor.message.text", FG);
        c.put("Colors.ui.editor.message.comment", COMMENT);
        c.put("Colors.ui.editor.message.gutterBorder", FG_GUTTER);
        c.put("Colors.ui.editor.message.lineNumbers", DARK3);
        c.put("Colors.ui.editor.message.separator", FG_GUTTER);
        c.put("Colors.ui.editor.message.selectionBackground", BLUE.darker());
        c.put("Colors.ui.editor.message.selectionForeground", FG);
        c.put("Colors.ui.editor.message.highlight.search", BLUE.darker());
        c.put("Colors.ui.editor.message.highlight.alert", BLUE.darker());
        c.put("Colors.ui.editor.message.highlight.defaultFixed", RED.darker().darker());
        c.put("Colors.ui.editor.message.compare.added", new Color(0x2b4a2f));
        c.put("Colors.ui.editor.message.compare.deleted", new Color(0x5a2a35));
        c.put("Colors.ui.editor.message.compare.modified", new Color(0x33467c));
        // syntax roles
        c.put("Colors.ui.editor.message.httpFirstLine", MAGENTA);
        c.put("Colors.ui.editor.message.headerName", CYAN);
        c.put("Colors.ui.editor.message.headerValue", FG_DARK);
        c.put("Colors.ui.editor.message.cookieName", BLUE);
        c.put("Colors.ui.editor.message.cookieValue", GREEN);
        c.put("Colors.ui.editor.message.paramName", BLUE);
        c.put("Colors.ui.editor.message.paramValue", GREEN);
        c.put("Colors.ui.editor.message.tagName", RED);
        c.put("Colors.ui.editor.message.tagDelimiter", FG_DARK);
        c.put("Colors.ui.editor.message.reservedWord", MAGENTA);
        c.put("Colors.ui.editor.message.reservedWord2", MAGENTA);
        c.put("Colors.ui.editor.message.function", BLUE);
        c.put("Colors.ui.editor.message.variable", YELLOW);
        c.put("Colors.ui.editor.message.operator", BLUE5);
        c.put("Colors.ui.editor.message.regex", BLUE5);
        c.put("Colors.ui.editor.message.literalString", GREEN);
        c.put("Colors.ui.editor.message.literalNumber", ORANGE);
        c.put("Colors.ui.editor.message.literalBoolean", ORANGE);
        c.put("Colors.ui.editor.message.literalQuote", FG_DARK);
        c.put("Colors.ui.editor.message.datatype", CYAN);
        c.put("Colors.ui.editor.message.cdata", CYAN);
        c.put("Colors.ui.editor.message.cdataDelimiter", CYAN);
        c.put("Colors.ui.editor.message.entityReference", CYAN);
        c.put("Colors.ui.editor.message.preprocessor", CYAN);
        c.put("Colors.ui.editor.message.processingInstruction", CYAN);
        c.put("Colors.ui.editor.message.annotation", GREEN);

        // Bambda / extension editor (Java-ish syntax roles)
        c.put("Colors.ui.editor.java.class", BLUE);
        c.put("Colors.ui.editor.java.interface", GREEN);
        c.put("Colors.ui.editor.java.method", BLUE);
        c.put("Colors.ui.editor.java.package", COMMENT);
        c.put("Colors.ui.editor.java.variable", YELLOW);
        c.put("Colors.ui.editor.java.error", RED);

        // Icons
        c.put("Colors.ui.icon.default", FG_DARK);
        c.put("Colors.ui.icon.disabled", COMMENT);
        c.put("Colors.ui.icon.hover", FG);
        c.put("Colors.ui.icon.white", FG);
        c.put("Colors.ui.icon.ai", MAGENTA);
        c.put("Colors.ui.icon.error", RED);
        c.put("Colors.ui.icon.warning", ORANGE);
        c.put("Colors.ui.icon.success", GREEN);
        c.put("Colors.ui.icon.information", CYAN);
        c.put("Colors.ui.icon.link", BLUE);
        c.put("Colors.ui.icon.linkHover", BLUE5);

        // Text roles
        c.put("Colors.ui.text.body", FG);
        c.put("Colors.ui.text.header", FG);
        c.put("Colors.ui.text.white", FG);
        c.put("Colors.ui.text.hover", FG);
        c.put("Colors.ui.text.disabled", COMMENT);
        c.put("Colors.ui.text.error", RED);
        c.put("Colors.ui.text.information", CYAN);
        c.put("Colors.ui.text.link", BLUE);
        c.put("Colors.ui.text.linkHover", BLUE5);
        c.put("Colors.ui.text.ai", MAGENTA);
        c.put("Colors.ui.text.aiHover", MAGENTA);

        // Scanner issue severity badges
        c.put("Colors.ui.issue.high", RED);
        c.put("Colors.ui.issue.medium", YELLOW);
        c.put("Colors.ui.issue.low", BLUE);
        c.put("Colors.ui.issue.info", COMMENT);

        // Issue/status badges
        c.put("Colors.ui.status.done", GREEN);
        c.put("Colors.ui.status.ignored", RED);
        c.put("Colors.ui.status.inProgress", MAGENTA);
        c.put("Colors.ui.status.new", BLUE5);
        c.put("Colors.ui.status.postponed", ORANGE);

        // HTTP verb badges (Target / site map)
        c.put("Colors.ui.target.method.get", MAGENTA);
        c.put("Colors.ui.target.method.post", BLUE);
        c.put("Colors.ui.target.method.put", CYAN);
        c.put("Colors.ui.target.method.patch", CYAN);
        c.put("Colors.ui.target.method.delete", RED);
        c.put("Colors.ui.target.method.head", CYAN);
        c.put("Colors.ui.target.method.options", MAGENTA);
        c.put("Colors.ui.target.method.connect", CYAN);
        c.put("Colors.ui.target.method.trace", CYAN);
        c.put("Colors.ui.target.method.unknown", COMMENT);

        // Repeater/Proxy tab colour tags — 15 slots, cycled across the
        // Tokyo Night accents so tags stay distinct from each other.
        Color[] groupAccents = { MAGENTA, RED, YELLOW, GREEN, BLUE, CYAN, RED.brighter(),
                                  COMMENT, MAGENTA.darker(), RED.darker(), BLUE.darker(),
                                  CYAN.darker(), new Color(0xc586c0), YELLOW.darker(), GREEN.darker() };
        for (int i = 0; i < groupAccents.length; i++)
        {
            c.put("Colors.ui.groups." + i + ".accent", groupAccents[i]);
            c.put("Colors.ui.groups." + i + ".background", BG_HIGHLIGHT);
        }

        return c;
    }

    /**
     * Overrides the RAW Colors.palette.* source values (mono greyscale
     * ramp + the 8 hued category ramps), since some components read these
     * directly rather than the derived Colors.ui.* keys. Each hued
     * category gets a matching Tokyo Night accent, blended from near-BG
     * (tier 1) up through the pure accent (core) to near-FG (tier 7/8 —
     * Burp's own data always has tier 7 == tier 8, so we mirror that).
     */
    private Map<String, Color> buildBurpPaletteColors()
    {
        Map<String, Color> c = new LinkedHashMap<>();

        // Greyscale ramp (mono.1 darkest .. mono.8 lightest, core = pure black reference)
        c.put("Colors.palette.mono.core", BG_DARK);
        c.put("Colors.palette.mono.1", BG_DARK);
        c.put("Colors.palette.mono.2", BG_HIGHLIGHT);
        c.put("Colors.palette.mono.3", FG_GUTTER);
        c.put("Colors.palette.mono.4", TERM_BLACK);
        c.put("Colors.palette.mono.5", DARK3);
        c.put("Colors.palette.mono.6", COMMENT);
        c.put("Colors.palette.mono.7", FG_DARK);
        c.put("Colors.palette.mono.8", FG);

        putRamp(c, "error", RED);
        putRamp(c, "warning", ORANGE);
        putRamp(c, "success", GREEN);
        putRamp(c, "info", BLUE);
        putRamp(c, "secondary", BLUE);
        putRamp(c, "hint", CYAN);
        putRamp(c, "tertiary", MAGENTA);
        putRamp(c, "primary", ORANGE);

        return c;
    }

    private void putRamp(Map<String, Color> c, String category, Color accent)
    {
        c.put("Colors.palette." + category + ".core", accent);
        c.put("Colors.palette." + category + ".1", blend(accent, BG_DARK, 0.85f));
        c.put("Colors.palette." + category + ".2", blend(accent, BG_DARK, 0.70f));
        c.put("Colors.palette." + category + ".3", blend(accent, BG, 0.55f));
        c.put("Colors.palette." + category + ".4", blend(accent, BG, 0.40f));
        c.put("Colors.palette." + category + ".5", blend(accent, FG, 0.25f));
        c.put("Colors.palette." + category + ".6", blend(accent, FG, 0.45f));
        Color tier7 = blend(accent, FG, 0.65f);
        c.put("Colors.palette." + category + ".7", tier7);
        c.put("Colors.palette." + category + ".8", tier7);
    }

    private static Color blend(Color a, Color b, float t)
    {
        int r = Math.round(a.getRed()   + (b.getRed()   - a.getRed())   * t);
        int g = Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t);
        int bl = Math.round(a.getBlue() + (b.getBlue()  - a.getBlue())  * t);
        return new Color(clamp(r), clamp(g), clamp(bl));
    }

    private static int clamp(int v)
    {
        return Math.max(0, Math.min(255, v));
    }

    /**
     * Logs every UIManager key whose name contains "Colors" to the
     * extension's Output tab, with its current value — run this after
     * applying overrides to confirm what actually took effect, or before
     * (comment out the override loop) to discover new keys on a future
     * Burp version.
     */
    private void dumpBurpColorKeys()
    {
        UIDefaults defaults = UIManager.getDefaults();
        TreeSet<String> keys = new TreeSet<>();
        for (Object key : defaults.keySet())
        {
            if (key instanceof String && ((String) key).contains("Colors"))
            {
                keys.add((String) key);
            }
        }

        logging.logToOutput("---- Burp Colors.* keys (" + keys.size() + ") ----");
        for (String key : keys)
        {
            Object value = defaults.get(key);
            String rendered = (value instanceof Color)
                ? toHex((Color) value)
                : String.valueOf(value);
            logging.logToOutput(key + " = " + rendered);
        }
        logging.logToOutput("---- end Colors.* dump ----");
    }

    private static String toHex(Color c)
    {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }

    private Map<String, Color> buildPalette()
    {
        Map<String, Color> colors = new LinkedHashMap<>();

        // Backgrounds
        colors.put("control", BG);
        colors.put("Panel.background", BG);
        colors.put("OptionPane.background", BG);
        colors.put("SplitPane.background", BG);
        colors.put("SplitPaneDivider.draggingColor", BG_HIGHLIGHT);
        colors.put("TabbedPane.background", BG_DARK);
        colors.put("TabbedPane.contentAreaColor", BG);
        colors.put("TabbedPane.selectedBackground", BG_HIGHLIGHT);
        colors.put("TabbedPane.hoverColor", BG_HIGHLIGHT);
        colors.put("TabbedPane.focusColor", BG_HIGHLIGHT);
        colors.put("TabbedPane.underlineColor", BLUE);
        colors.put("TabbedPane.inactiveUnderlineColor", DARK3);
        colors.put("ToolBar.background", BG_DARK);
        colors.put("MenuBar.background", BG_DARK);
        colors.put("Menu.background", BG);
        colors.put("MenuItem.background", BG);
        colors.put("PopupMenu.background", BG);
        colors.put("ScrollPane.background", BG);
        colors.put("Viewport.background", BG);
        colors.put("Table.background", BG);
        colors.put("Table.alternateRowColor", BG_HIGHLIGHT);
        colors.put("TableHeader.background", BG_DARK);
        colors.put("Tree.background", BG);
        colors.put("List.background", BG);
        colors.put("TextField.background", BG_DARK);
        colors.put("TextArea.background", BG_DARK);
        colors.put("TextPane.background", BG_DARK);
        colors.put("EditorPane.background", BG_DARK);
        colors.put("PasswordField.background", BG_DARK);
        colors.put("ComboBox.background", BG_DARK);
        colors.put("Spinner.background", BG_DARK);
        colors.put("ToggleButton.background", BG_HIGHLIGHT);
        colors.put("Button.background", BG_HIGHLIGHT);
        colors.put("Button.default.background", BLUE.darker());
        colors.put("CheckBox.background", BG);
        colors.put("RadioButton.background", BG);
        colors.put("ProgressBar.background", BG_DARK);
        colors.put("ProgressBar.foreground", BLUE);
        colors.put("Separator.foreground", FG_GUTTER);
        colors.put("Slider.background", BG);
        colors.put("ToolTip.background", BG_HIGHLIGHT);
        colors.put("DesktopPane.background", BG_DARK);
        colors.put("InternalFrame.activeTitleBackground", BG_DARK);
        colors.put("TitlePane.background", BG_DARK);
        colors.put("TitlePane.inactiveBackground", BG_DARK);
        colors.put("RootPane.background", BG);

        // Foregrounds / text
        colors.put("text", FG);
        colors.put("textText", FG);
        colors.put("Label.foreground", FG);
        colors.put("Label.disabledForeground", COMMENT);
        colors.put("Panel.foreground", FG);
        colors.put("CheckBox.foreground", FG);
        colors.put("RadioButton.foreground", FG);
        colors.put("ToggleButton.foreground", FG);
        colors.put("Button.foreground", FG);
        colors.put("Button.default.foreground", FG);
        colors.put("TabbedPane.foreground", FG_DARK);
        colors.put("TabbedPane.selectedForeground", FG);
        colors.put("Menu.foreground", FG);
        colors.put("MenuItem.foreground", FG);
        colors.put("PopupMenu.foreground", FG);
        colors.put("Table.foreground", FG);
        colors.put("TableHeader.foreground", FG_DARK);
        colors.put("Tree.foreground", FG);
        colors.put("List.foreground", FG);
        colors.put("TextField.foreground", FG);
        colors.put("TextArea.foreground", FG);
        colors.put("TextPane.foreground", FG);
        colors.put("EditorPane.foreground", FG);
        colors.put("PasswordField.foreground", FG);
        colors.put("ComboBox.foreground", FG);
        colors.put("ToolTip.foreground", FG);
        colors.put("OptionPane.messageForeground", FG);
        colors.put("TitlePane.foreground", FG);
        colors.put("InternalFrame.activeTitleForeground", FG);

        // Selection
        colors.put("textHighlight", BLUE.darker());
        colors.put("Table.selectionBackground", BLUE5.darker().darker());
        colors.put("Table.selectionForeground", FG);
        colors.put("Tree.selectionBackground", BLUE5.darker().darker());
        colors.put("Tree.selectionForeground", FG);
        colors.put("List.selectionBackground", BLUE5.darker().darker());
        colors.put("List.selectionForeground", FG);
        colors.put("TextField.selectionBackground", BLUE.darker());
        colors.put("TextField.selectionForeground", FG);
        colors.put("TextArea.selectionBackground", BLUE.darker());
        colors.put("TextArea.selectionForeground", FG);
        colors.put("MenuItem.selectionBackground", BG_HIGHLIGHT);
        colors.put("MenuItem.selectionForeground", BLUE);
        colors.put("TabbedPane.selectionBackground", BG_HIGHLIGHT);

        // Borders / lines / carets
        colors.put("Component.borderColor", FG_GUTTER);
        colors.put("Component.focusColor", BLUE);
        colors.put("Component.focusedBorderColor", BLUE);
        colors.put("TextField.caretForeground", FG);
        colors.put("TextArea.caretForeground", FG);
        colors.put("Table.gridColor", FG_GUTTER);
        colors.put("Tree.hash", FG_GUTTER);
        colors.put("ScrollBar.thumb", DARK3);
        colors.put("ScrollBar.track", BG_DARK);
        colors.put("ScrollBar.thumbHighlight", TERM_BLACK);
        colors.put("ScrollBar.hoverThumbColor", TERM_BLACK);

        // Accent / semantic colors some Burp panels reuse for status/syntax
        colors.put("Actions.Blue", BLUE);
        colors.put("Actions.Red", RED);
        colors.put("Actions.Yellow", YELLOW);
        colors.put("Actions.Green", GREEN);
        colors.put("Objects.Blue", CYAN);
        colors.put("Objects.Pink", MAGENTA);
        colors.put("Objects.Orange", ORANGE);
        colors.put("Objects.Green", GREEN);
        colors.put("Objects.RedStatus", RED);
        colors.put("Objects.GreyOut", COMMENT);

        return colors;
    }

    private void refreshAllWindows()
    {
        for (Window window : Window.getWindows())
        {
            SwingUtilities.updateComponentTreeUI(window);
            window.revalidate();
            window.repaint();
        }
    }
}
