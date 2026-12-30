package com.loopy.shoestore.ui.theme;

import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Font;
import java.util.Map;

/**
 * Clean White & Sky-Blue desktop theme inspired by modern inventory management suites
 * (crisp #FFFFFF surfaces, #F0F7FA airy canvas, #1677C8 / #2998E4 sky-blue accents,
 * soft #C3E5FF active sidebar pill, and #E05A5A coral-red cancel/destructive buttons).
 */
public final class ThemeManager {

    // Surfaces & Canvas
    public static final Color CANVAS_BG = new Color(240, 247, 250);          // #F0F7FA Soft cool-gray canvas
    public static final Color SURFACE_BG = Color.WHITE;                      // #FFFFFF Pure white cards & sidebar
    public static final Color BORDER_LIGHT = new Color(226, 232, 240);       // #E2E8F0 Hairline borders
    public static final Color BORDER_INPUT = new Color(203, 213, 225);       // #CBD5E1 Input & button borders

    // Sidebar States
    public static final Color SIDEBAR_ACTIVE_BG = new Color(195, 229, 255);  // #C3E5FF Active sky-blue pill
    public static final Color SIDEBAR_HOVER_BG = new Color(236, 246, 255);   // #ECF6FF Subtle hover pill
    public static final Color SIDEBAR_ACTIVE_FG = new Color(12, 74, 110);    // #0C4A6E Deep sky navy

    // Brand & Actions
    public static final Color BRAND_PRIMARY = new Color(22, 119, 200);       // #1677C8 Dialog banner & brand blue
    public static final Color BRAND_BUTTON = new Color(41, 152, 228);        // #2998E4 Primary CTA blue
    public static final Color BRAND_HOVER = new Color(24, 126, 199);         // #187EC7 Hover blue
    public static final Color BRAND_TEXT_NAVY = new Color(15, 58, 93);       // #0F3A5D Toolbar uppercase labels

    // Typography
    public static final Color TEXT_PRIMARY = new Color(30, 41, 59);          // #1E293B Dark slate
    public static final Color TEXT_SECONDARY = new Color(71, 85, 105);       // #475569 Medium slate
    public static final Color TEXT_MUTED = new Color(100, 116, 139);         // #64748B Muted hint

    // Table Palette
    public static final Color TABLE_HEADER_BG = new Color(243, 246, 249);    // #F3F6F9 Soft cool header
    public static final Color TABLE_HEADER_FG = new Color(51, 65, 85);       // #334155 Header text
    public static final Color TABLE_ROW_ALT = new Color(250, 252, 254);      // #FAFCFE Subtle zebra tint
    public static final Color TABLE_GRID = new Color(238, 242, 246);         // #EEF2F6 Hairline horizontal divider
    public static final Color TABLE_SELECTION_BG = new Color(219, 234, 254); // #DBEAFE Soft sky selection
    public static final Color TABLE_SELECTION_FG = new Color(15, 23, 42);    // #0F172A High-contrast selected text

    // Semantic Status Colors
    public static final Color SUCCESS_GREEN = new Color(22, 163, 74);        // #16A34A
    public static final Color WARNING_AMBER = new Color(217, 119, 6);        // #D97706
    public static final Color DANGER_RED = new Color(224, 90, 90);           // #E05A5A Soft coral-red

    private ThemeManager() {
    }

    public static void initLight() {
        applyDefaults();
        FlatLightLaf.setup();
    }

    private static void applyDefaults() {
        FlatLightLaf.setGlobalExtraDefaults(Map.of(
                "@accentColor", "#1677C8",
                "@accentBaseColor", "#2998E4",
                "@background", "#FFFFFF"
        ));

        UIManager.put("Button.arc", 10);
        UIManager.put("Component.arc", 10);
        UIManager.put("TextComponent.arc", 8);
        UIManager.put("ProgressBar.arc", 8);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.innerFocusWidth", 0);
        UIManager.put("Component.borderColor", BORDER_INPUT);
        UIManager.put("Component.focusedBorderColor", BRAND_BUTTON);

        UIManager.put("ScrollBar.width", 9);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.thumbInsets", new java.awt.Insets(2, 2, 2, 2));
        UIManager.put("ScrollBar.showButtons", false);

        UIManager.put("Table.rowHeight", 38);
        UIManager.put("Table.showHorizontalLines", true);
        UIManager.put("Table.showVerticalLines", false);
        UIManager.put("Table.gridColor", TABLE_GRID);
        UIManager.put("Table.background", Color.WHITE);
        UIManager.put("Table.selectionBackground", TABLE_SELECTION_BG);
        UIManager.put("Table.selectionForeground", TABLE_SELECTION_FG);
        UIManager.put("Table.focusCellHighlightBorder", javax.swing.BorderFactory.createEmptyBorder());

        UIManager.put("TableHeader.height", 40);
        UIManager.put("TableHeader.background", TABLE_HEADER_BG);
        UIManager.put("TableHeader.foreground", TABLE_HEADER_FG);
        UIManager.put("TableHeader.separatorColor", BORDER_LIGHT);
        UIManager.put("TableHeader.bottomSeparatorColor", BORDER_LIGHT);

        UIManager.put("TabbedPane.tabHeight", 40);
        UIManager.put("TabbedPane.selectedBackground", Color.WHITE);
        UIManager.put("TabbedPane.underlineColor", BRAND_PRIMARY);
        UIManager.put("TabbedPane.hoverColor", SIDEBAR_HOVER_BG);

        UIManager.put("Panel.background", Color.WHITE);
        UIManager.put("Viewport.background", Color.WHITE);
        UIManager.put("TitlePane.unifiedBackground", true);
        UIManager.put("defaultFont", new Font("Segoe UI", Font.PLAIN, 13));
    }
}
