package com.strenthphone.render;


import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * A web browser on the Chromium engine with an iOS-style look. With chrome it has an address
 * bar, tabs and a start page; without it, it is a single-site web app such as YouTube.
 */
final class BrowserApp implements ExtraApp {
    private static final int W = PhoneScreenCanvas.WIDTH;
    private static final int H = PhoneScreenCanvas.HEIGHT;
    private static final int TOP = 56;
    private static final int BAR_FULL = 148;
    private static final int BAR_SMALL = 84;
    private static final int BAR_APP = 100;
    private static final int MAX_TABS = 4;
    /** How long the full bar stays after a page finishes. */
    private static final long FINISH_MS = 350;
    private static final String START = "about:start";
    private static final Color BLUE = new Color(0x00, 0x7A, 0xFF);
    private static final Color BAR = new Color(0xF6, 0xF6, 0xF8);
    private static final Color FADED = new Color(0xB8, 0xB8, 0xBE);

    private static final String[][] FAVOURITES = {
            {"Google", "https://www.google.com/"}, {"YouTube", "https://www.youtube.com/"},
            {"TikTok", "https://www.tiktok.com/"}, {"X", "https://x.com/"},
            {"Wikipedia", "https://en.m.wikipedia.org/"}, {"Reddit", "https://www.reddit.com/"},
    };

    private static final class Tab {
        BrowserTab browser;
        String url;
        BufferedImage preview;
        /** The loading bar: how full it is, and when the page started or finished. */
        float loaded;
        boolean loading;
        long loadingSince;
        long loadedAt;

        Tab(String url) {
            this.url = url;
        }
    }

    private final String home;
    private final boolean chrome;
    private final List<Tab> tabs = new ArrayList<>();
    private int current;

    private boolean editing;
    private String address = "";
    private boolean pageKeyboard;
    private boolean small;
    private boolean overview;

    private long overviewChanged;
    private long editChanged;
    private long slideStarted;
    private BufferedImage slideFrom;
    private int slideDirection;
    private float barAmount;
    private long lastShown;
    private long lastPause;
    private long lastWatch;
    /** The page holding the left mouse button, and where the mouse last was on it. */
    private BrowserTab held;
    private int heldX;
    private int heldY;

    BrowserApp(String home, boolean chrome) {
        this.home = home;
        this.chrome = chrome;
        tabs.add(new Tab(home));
    }

    private Tab tab() {
        return tabs.get(current);
    }

    private int bottom() {
        return H - (chrome ? (small ? BAR_SMALL : BAR_FULL) : BAR_APP);
    }

    private static boolean ready() {
        return BrowserTab.ready();
    }

    /** Creates the page for the current tab the first time it is needed, and keeps its size right. */
    private BrowserTab page() {
        Tab tab = tab();
        if (!ready() || START.equals(tab.url)) {
            return null;
        }
        if (tab.browser == null) {
            tab.browser = BrowserTab.open(tab.url, W, bottom() - TOP);
        }
        return tab.browser;
    }

    private void fit() {
        BrowserTab page = tab().browser;
        if (page != null) {
            page.resize(W, bottom() - TOP);
        }
    }

    /** Stops video and sound once the app is no longer on screen. */
    void tick() {
        long now = System.currentTimeMillis();
        if (lastShown != 0 && now - lastShown > 750 && now - lastPause > 2000) {
            lastPause = now;
            pageKeyboard = false;
            for (Tab tab : tabs) {
                pause(tab);
            }
        }
    }

    private static void pause(Tab tab) {
        if (tab.browser != null) {
            tab.browser.executeJavaScript(
                    "document.querySelectorAll('video,audio').forEach(function(m){m.pause()})", tab.url, 0);
        }
    }

    /** True when typed keys belong to a text box on the page. */
    private boolean inTextBox() {
        BrowserTab page = tab().browser;
        return page != null && !overview && (pageKeyboard || page.textFocused);
    }

    @Override
    public boolean typing() {
        return editing || inTextBox();
    }

    @Override
    public int stateHash() {
        lastShown = System.currentTimeMillis();
        BrowserTab page = page();
        updateLoading(tab(), page);
        if (page != null && lastShown - lastWatch > (page.isLoading() ? 150 : 500)) {
            lastWatch = lastShown;
            page.executeJavaScript(BrowserTab.WATCH_FOCUS, tab().url, 0);
        }
        long now = System.nanoTime();
        boolean moving = progress(overviewChanged, now) < 1 || progress(editChanged, now) < 1
                || progress(slideStarted, now) < 1 || Math.abs(barAmount - (small ? 1 : 0)) > 0.01f
                || (page != null && page.isLoading()) || lastShown - tab().loadedAt < FINISH_MS;
        int h = page == null ? 0 : page.frames();
        h = 31 * h + address.hashCode();
        h = 31 * h + current + 8 * tabs.size();
        h = 31 * h + (editing ? 1 : 0) + (overview ? 2 : 0) + (inTextBox() ? 4 : 0) + (small ? 8 : 0) + (ready() ? 16 : 0);
        return moving ? 31 * h + (int) (now / 16_000_000L) : h;
    }

    /**
     * The engine only says whether a page is loading, so the bar is built from what the page
     * reports (document parsed, images arrived), creeps between those, and fills when loading ends.
     */
    private void updateLoading(Tab tab, BrowserTab page) {
        boolean loading = page != null && page.isLoading();
        long now = System.currentTimeMillis();
        if (loading && !tab.loading) {
            restartBar(tab, page);
        } else if (!loading && tab.loading) {
            tab.loadedAt = now;
        }
        tab.loading = loading;
        if (loading) {
            float creep = 0.1f + 0.35f * (1 - (float) Math.exp(-(now - tab.loadingSince) / 2500.0));
            float goal = Math.min(0.95f, Math.max(creep, page.documentProgress));
            tab.loaded += Math.max(0, goal - tab.loaded) * 0.12f;
        } else if (tab.loaded > 0) {
            tab.loaded += (1 - tab.loaded) * 0.35f;
            if (now - tab.loadedAt >= FINISH_MS) {
                tab.loaded = 0;
            }
        }
    }

    private static void restartBar(Tab tab, BrowserTab page) {
        page.documentProgress = 0;
        tab.loaded = 0.05f;
        tab.loadingSince = System.currentTimeMillis();
        tab.loadedAt = 0;
    }

    private void loadingBar(Graphics2D g, int x, int y, int width) {
        if (tab().loaded > 0) {
            g.setColor(BLUE);
            g.fillRect(x, y, Math.round(width * Math.min(1f, tab().loaded)), 3);
        }
    }

    private static float progress(long since, long now) {
        float t = Math.min(1f, (now - since) / 280_000_000f);
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }

    // Drawing

    @Override
    public void draw(Graphics2D g, PhoneAppRenderer.StatusBarDrawer statusBar) {
        lastShown = System.currentTimeMillis();
        long now = System.nanoTime();
        barAmount += ((small ? 1 : 0) - barAmount) * 0.3f;
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, W, H);

        BrowserTab page = page();
        if (page != null) {
            tab().url = page.getURL() == null || page.getURL().isEmpty() ? tab().url : page.getURL();
        }
        Shape clip = g.getClip();
        g.clipRect(0, TOP, W, bottom() - TOP);
        if (START.equals(tab().url)) {
            favourites(g, TOP + 40);
        } else if (page == null) {
            ExtraApps.centred(g, "Getting the browser ready\u2026", 20, Font.BOLD, Color.BLACK, W / 2, 340);
            ExtraApps.centred(g, "The first launch downloads the web engine.", 15, Font.PLAIN, Color.GRAY, W / 2, 372);
            ExtraApps.centred(g, "If this stays here, restart Minecraft.", 15, Font.PLAIN, Color.GRAY, W / 2, 394);
        } else {
            page.paint(g, 0, TOP);
        }
        float slide = progress(slideStarted, now);
        if (slide < 1 && slideFrom != null) {
            g.drawImage(slideFrom, Math.round(slideDirection * slide * W), TOP, null);
        }
        g.setClip(clip);

        if (chrome) {
            toolbar(g);
        } else {
            appBar(g);
        }
        if (editing || progress(editChanged, now) < 1) {
            editor(g, editing ? progress(editChanged, now) : 1 - progress(editChanged, now));
        }
        float zoom = overview ? progress(overviewChanged, now) : 1 - progress(overviewChanged, now);
        if (overview || zoom > 0.001f) {
            overview(g, zoom);
        }
        statusBar.draw(g, true, !overview);
        ExtraApps.homeBar(g);
    }

    private void favourites(Graphics2D g, int y) {
        ExtraApps.text(g, "Favorites", 24, Font.BOLD, Color.BLACK, 32, y);
        for (int i = 0; i < FAVOURITES.length; i++) {
            int x = 32 + (i % 4) * 118;
            int top = y + 24 + (i / 4) * 116;
            g.setColor(Color.getHSBColor(i * 0.17f, 0.55f, 0.85f));
            g.fill(new RoundRectangle2D.Float(x, top, 90, 72, 20, 20));
            ExtraApps.centred(g, FAVOURITES[i][0].substring(0, 1), 32, Font.BOLD, Color.WHITE, x + 45, top + 48);
            ExtraApps.centred(g, FAVOURITES[i][0], 13, Font.PLAIN, Color.BLACK, x + 45, top + 94);
        }
    }

    private String favouriteAt(float mx, float my, int y) {
        for (int i = 0; i < FAVOURITES.length; i++) {
            if (ExtraApps.in(mx, my, 32 + (i % 4) * 118, y + 24 + (i / 4) * 116, 90, 100)) {
                return FAVOURITES[i][1];
            }
        }
        return null;
    }

    private String host() {
        if (START.equals(tab().url)) {
            return "Search or enter website name";
        }
        try {
            String host = URI.create(tab().url).getHost();
            return host == null ? tab().url : host.replaceFirst("^(www|m)\\.", "");
        } catch (IllegalArgumentException e) {
            return tab().url;
        }
    }

    private void toolbar(Graphics2D g) {
        int top = H - Math.round(BAR_FULL + (BAR_SMALL - BAR_FULL) * barAmount);
        g.setColor(BAR);
        g.fillRect(0, top, W, H - top);
        g.setColor(new Color(0, 0, 0, 30));
        g.fillRect(0, top, W, 1);
        if (small) {
            loadingBar(g, 0, top, W);
            ExtraApps.centred(g, host(), 14, Font.PLAIN, Color.BLACK, W / 2, top + 24);
            return;
        }
        int pill = H - 140;
        g.setColor(Color.WHITE);
        g.fill(new RoundRectangle2D.Float(16, pill, W - 32, 44, 24, 24));
        BrowserTab page = tab().browser;
        loadingBar(g, 28, pill + 41, W - 56);
        keyboardIcon(g, 30, pill + 13, inTextBox() ? BLUE : Color.DARK_GRAY);
        ExtraApps.centred(g, host(), 17, Font.PLAIN, START.equals(tab().url) ? Color.GRAY : Color.BLACK, W / 2, pill + 28);
        if (page != null) {
            reloadIcon(g, W - 48, pill + 22, page.isLoading());
        }
        int y = H - 72;
        chevron(g, 52, y, -1, page != null && page.canGoBack() ? BLUE : FADED);
        chevron(g, 154, y, 1, page != null && page.canGoForward() ? BLUE : FADED);
        g.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(BLUE);
        g.drawLine(W / 2 - 11, y, W / 2 + 11, y);
        g.drawLine(W / 2, y - 11, W / 2, y + 11);
        g.drawRoundRect(400, y - 6, 18, 18, 6, 6);
        g.drawRoundRect(407, y - 13, 18, 18, 6, 6);
        ExtraApps.centred(g, Integer.toString(tabs.size()), 14, Font.BOLD, BLUE, 458, y + 5);
    }

    private void appBar(Graphics2D g) {
        int top = H - BAR_APP;
        g.setColor(BAR);
        g.fillRect(0, top, W, BAR_APP);
        loadingBar(g, 0, top, W);
        BrowserTab page = tab().browser;
        chevron(g, 70, top + 26, -1, page != null && page.canGoBack() ? BLUE : FADED);
        reloadIcon(g, W / 2, top + 26, page != null && page.isLoading());
        keyboardIcon(g, W - 92, top + 17, inTextBox() ? BLUE : Color.DARK_GRAY);
    }

    private static void chevron(Graphics2D g, int cx, int cy, int direction, Color color) {
        g.setColor(color);
        g.setStroke(new BasicStroke(3.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(cx - 5 * direction, cy - 11, cx + 6 * direction, cy);
        g.drawLine(cx + 6 * direction, cy, cx - 5 * direction, cy + 11);
    }

    private static void reloadIcon(Graphics2D g, int cx, int cy, boolean stop) {
        g.setColor(Color.DARK_GRAY);
        g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (stop) {
            g.drawLine(cx - 7, cy - 7, cx + 7, cy + 7);
            g.drawLine(cx + 7, cy - 7, cx - 7, cy + 7);
        } else {
            g.drawArc(cx - 9, cy - 9, 18, 18, 60, 280);
            g.drawLine(cx + 5, cy - 8, cx + 10, cy - 10);
            g.drawLine(cx + 5, cy - 8, cx + 9, cy - 3);
        }
    }

    private static void keyboardIcon(Graphics2D g, int x, int y, Color color) {
        g.setColor(color);
        g.setStroke(new BasicStroke(2));
        g.drawRoundRect(x, y, 28, 18, 5, 5);
        for (int i = 0; i < 4; i++) {
            g.fillRect(x + 5 + i * 5, y + 5, 3, 3);
        }
        g.fillRect(x + 8, y + 11, 12, 3);
    }

    private void editor(Graphics2D g, float shown) {
        int y = Math.round((1 - shown) * (H - TOP));
        g.setColor(BAR);
        g.fillRect(0, TOP + y, W, H - TOP);
        g.setColor(Color.WHITE);
        g.fill(new RoundRectangle2D.Float(16, TOP + 12 + y, W - 120, 44, 22, 22));
        Shape clip = g.getClip();
        g.clipRect(28, TOP + 12 + y, W - 144, 44);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 17));
        int width = g.getFontMetrics().stringWidth(address);
        int x = 30 - Math.max(0, width - (W - 152));
        g.setColor(address.isEmpty() ? Color.GRAY : Color.BLACK);
        g.drawString(address.isEmpty() ? "Search or enter website name" : address, x, TOP + 40 + y);
        g.setColor(BLUE);
        g.fillRect(x + width + 1, TOP + 22 + y, 2, 24);
        g.setClip(clip);
        ExtraApps.centred(g, "Cancel", 17, Font.PLAIN, BLUE, W - 56, TOP + 40 + y);
        favourites(g, TOP + 116 + y);
    }

    private static int cardX(int i) {
        return 24 + (i % 2) * 244;
    }

    private static int cardY(int i) {
        return 84 + (i / 2) * 344;
    }

    private void overview(Graphics2D g, float zoom) {
        g.setColor(new Color(0x2C, 0x2C, 0x2E, Math.round(255 * zoom)));
        g.fillRect(0, 0, W, H);
        for (int n = 0; n < tabs.size(); n++) {
            // The current tab is drawn last so it grows out of, and shrinks into, the whole page.
            int i = (current + 1 + n) % tabs.size();
            float t = i == current ? zoom : 1;
            int x = Math.round(cardX(i) * t);
            int y = Math.round(TOP + (cardY(i) - TOP) * t);
            int w = Math.round(W + (220 - W) * t);
            int h = Math.round((H - TOP - BAR_FULL) + (320 - (H - TOP - BAR_FULL)) * t);
            Shape shape = new RoundRectangle2D.Float(x, y, w, h, 32 * t, 32 * t);
            g.setColor(Color.WHITE);
            g.fill(shape);
            Shape clip = g.getClip();
            g.clip(shape);
            BufferedImage preview = tabs.get(i).preview;
            if (preview != null) {
                g.drawImage(preview, x, y, w, preview.getHeight() * w / preview.getWidth(), null);
            } else {
                ExtraApps.centred(g, "Start Page", 16, Font.BOLD, Color.GRAY, x + w / 2, y + h / 2);
            }
            g.setClip(clip);
            if (overview && zoom > 0.99f) {
                g.setColor(new Color(0, 0, 0, 150));
                g.fillOval(x + w - 36, y + 8, 28, 28);
                g.setColor(Color.WHITE);
                g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawLine(x + w - 27, y + 17, x + w - 17, y + 27);
                g.drawLine(x + w - 17, y + 17, x + w - 27, y + 27);
            }
        }
        if (overview) {
            ExtraApps.centred(g, "+", 36, Font.PLAIN, Color.WHITE, 60, H - 62);
            ExtraApps.centred(g, "Done", 19, Font.BOLD, Color.WHITE, W - 60, H - 66);
        }
    }

    // Input

    @Override
    public void click(float mx, float my) {
        if (overview) {
            clickOverview(mx, my);
        } else if (editing) {
            String favourite = favouriteAt(mx, my, TOP + 116);
            if (favourite != null) {
                go(favourite);
                setEditing(false);
            } else if (ExtraApps.in(mx, my, W - 100, TOP + 8, 100, 52)) {
                setEditing(false);
            }
        } else if (my >= TOP && my < bottom()) {
            if (START.equals(tab().url)) {
                String favourite = favouriteAt(mx, my, TOP + 40);
                if (favourite != null) {
                    go(favourite);
                }
                return;
            }
            BrowserTab page = tab().browser;
            if (page != null) {
                int x = Math.round(mx);
                int y = Math.round(my) - TOP;
                page.setFocus(true);
                page.sendMouseMove(x, y);
                release();
                page.sendMousePress(x, y, ExtraApps.LEFT_BUTTON);
                held = page;
                heldX = x;
                heldY = y;
            }
        } else if (chrome) {
            clickToolbar(mx, my);
        } else {
            BrowserTab page = tab().browser;
            if (mx < 150) {
                history(-1);
            } else if (mx > W - 150) {
                toggleKeyboard();
            } else if (page != null) {
                page.reload();
            }
        }
    }

    private void clickToolbar(float mx, float my) {
        if (small) {
            small = false;
            fit();
            return;
        }
        BrowserTab page = tab().browser;
        if (my < H - 94) {
            if (mx < 72) {
                toggleKeyboard();
            } else if (mx > W - 72 && page != null) {
                if (page.isLoading()) {
                    page.stopLoad();
                } else {
                    page.reload();
                }
            } else {
                address = START.equals(tab().url) ? "" : tab().url;
                setEditing(true);
            }
        } else if (mx < 102) {
            history(-1);
        } else if (mx < 206) {
            history(1);
        } else if (mx < W / 2 + 50) {
            newTab();
        } else if (mx > 370) {
            if (page != null) {
                tab().preview = page.snapshot();
            }
            pageKeyboard = false;
            overview = true;
            overviewChanged = System.nanoTime();
        }
    }

    private void clickOverview(float mx, float my) {
        for (int i = 0; i < tabs.size(); i++) {
            int x = cardX(i);
            int y = cardY(i);
            if (ExtraApps.in(mx, my, x + 172, y, 48, 48)) {
                closeTab(i);
                return;
            }
            if (ExtraApps.in(mx, my, x, y, 220, 320)) {
                pause(tab());
                current = i;
                leaveOverview();
                return;
            }
        }
        if (my > H - 100 && my < H - 52) {
            if (mx < 130) {
                newTab();
            } else if (mx > W - 130) {
                leaveOverview();
            }
        }
    }

    private void leaveOverview() {
        overview = false;
        overviewChanged = System.nanoTime();
        fit();
    }

    private void newTab() {
        if (tabs.size() < MAX_TABS) {
            pause(tab());
            tabs.add(new Tab(home));
            current = tabs.size() - 1;
        }
        pageKeyboard = false;
        small = false;
        if (overview) {
            leaveOverview();
        }
    }

    private void closeTab(int i) {
        release();
        Tab gone = tabs.remove(i);
        if (gone.browser != null) {
            gone.browser.close();
        }
        if (tabs.isEmpty()) {
            tabs.add(new Tab(home));
        }
        if (current > i || current >= tabs.size()) {
            current = Math.max(0, current - 1);
        }
    }

    private void history(int direction) {
        BrowserTab page = tab().browser;
        if (page == null || (direction < 0 ? !page.canGoBack() : !page.canGoForward())) {
            return;
        }
        slideFrom = page.snapshot();
        slideDirection = -direction;
        slideStarted = System.nanoTime();
        if (direction < 0) {
            page.goBack();
        } else {
            page.goForward();
        }
    }

    private void toggleKeyboard() {
        BrowserTab page = tab().browser;
        pageKeyboard = !pageKeyboard && page != null;
        if (pageKeyboard) {
            page.setFocus(true);
        }
    }

    private void setEditing(boolean on) {
        editing = on;
        pageKeyboard = false;
        editChanged = System.nanoTime();
    }

    /** Only ever opens web addresses; anything else becomes a search. */
    private void go(String text) {
        String s = text.trim();
        if (s.isEmpty()) {
            return;
        }
        String lower = s.toLowerCase();
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) {
            s = s.matches("[^\\s:]+\\.[A-Za-z]{2,}(/\\S*)?")
                    ? "https://" + s
                    : "https://www.google.com/search?q=" + URLEncoder.encode(s, StandardCharsets.UTF_8);
        }
        small = false;
        tab().url = s;
        if (tab().browser != null) {
            restartBar(tab(), tab().browser);
            tab().browser.loadURL(s);
            fit();
        }
    }

    @Override
    public void drag(float mx, float my) {
        if (held != null) {
            // Kept inside the page, so a slider can still be pulled all the way to its end.
            heldX = Math.max(0, Math.min(W - 1, Math.round(mx)));
            heldY = Math.max(0, Math.min(bottom() - TOP - 1, Math.round(my) - TOP));
            held.sendMouseMove(heldX, heldY);
        }
    }

    @Override
    public void release() {
        if (held != null) {
            held.sendMouseRelease(heldX, heldY, ExtraApps.LEFT_BUTTON);
            held = null;
        }
    }

    @Override
    public boolean scroll(float mx, float my, double amount) {
        BrowserTab page = tab().browser;
        if (overview || editing || page == null || my < TOP || my >= bottom()) {
            return false;
        }
        page.sendMouseWheel(Math.round(mx), Math.round(my) - TOP, amount, 0);
        if (chrome && small != amount < 0 && amount != 0) {
            small = amount < 0;
            fit();
        }
        return true;
    }

    @Override
    public void type(String character) {
        if (editing) {
            if (address.length() < 500) {
                address += character;
            }
        } else if (!overview && tab().browser != null && !START.equals(tab().url)) {
            // Also sent outside text boxes, for the page's own keyboard shortcuts.
            tab().browser.setFocus(true);
            for (char c : character.toCharArray()) {
                tab().browser.sendKeyTyped(c, 0);
            }
        }
    }

    // Key numbers differ between the GLFW (up to 26.2) and SDL (26.3+) versions of the game.
    private static boolean isEnter(int key) {
        return key == 257 || key == 335 || key == 13 || key == 0x40000058;
    }

    private static boolean isPaste(int key, int modifiers) {
        return (key == 86 && (modifiers & 0x2) != 0) || (key == 118 && (modifiers & 0xC0) != 0);
    }

    private static boolean isFunctionKey(int key) {
        return (key >= 290 && key <= 314) || (key >= 0x4000003A && key <= 0x40000045);
    }

    @Override
    public boolean key(int key, int scancode, int modifiers, boolean phoneKey) {
        if (editing) {
            if (isPaste(key, modifiers)) {
                type(ExtraApps.clipboard().replaceAll("\\p{Cntrl}", ""));
                return true;
            }
            return false;
        }
        BrowserTab page = tab().browser;
        // Outside a text box the phone's own keys (mouse lock, close, calls) keep their job.
        if (overview || page == null || START.equals(tab().url) || isFunctionKey(key) || (phoneKey && !inTextBox())) {
            return false;
        }
        page.setFocus(true);
        page.sendKeyPress(key, scancode, modifiers);
        if (isEnter(key)) {
            page.sendKeyTyped('\r', modifiers);
        }
        page.sendKeyRelease(key, scancode, modifiers);
        return true;
    }

    @Override
    public void backspace() {
        if (editing && !address.isEmpty()) {
            address = address.substring(0, address.length() - 1);
        }
    }

    @Override
    public void enter() {
        if (editing) {
            go(address);
            setEditing(false);
        }
    }
}
