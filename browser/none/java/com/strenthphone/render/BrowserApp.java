package com.strenthphone.render;

import java.awt.*;

/** Stands in on Minecraft versions that have no web engine build. */
final class BrowserApp implements ExtraApp {
    BrowserApp(String home, boolean chrome) {
    }

    @Override
    public void draw(Graphics2D g, PhoneAppRenderer.StatusBarDrawer statusBar) {
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, PhoneScreenCanvas.WIDTH, PhoneScreenCanvas.HEIGHT);
        ExtraApps.centred(g, "Not available on this version", 20, Font.BOLD, Color.BLACK, PhoneScreenCanvas.WIDTH / 2, 380);
        ExtraApps.centred(g, "There is no web engine for this Minecraft yet.", 15, Font.PLAIN, Color.GRAY, PhoneScreenCanvas.WIDTH / 2, 412);
        statusBar.draw(g, true, true);
        ExtraApps.homeBar(g);
    }

    @Override
    public void click(float mx, float my) {
    }

    @Override
    public int stateHash() {
        return 0;
    }

    void tick() {
    }
}
