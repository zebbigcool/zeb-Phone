package com.strenthphone.render;

import com.cinemamod.mcef.MCEF;
import com.cinemamod.mcef.MCEFBrowser;
import org.cef.browser.CefBrowser;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** One Chromium page whose frames are kept as a Java2D image for the phone screen. */
final class BrowserTab extends MCEFBrowser {
    private BufferedImage page;
    private BufferedImage popup;
    private Rectangle popupAt;
    private int frames;

    private BrowserTab(String url) {
        super(MCEF.getClient(), url, false);
    }

    static BrowserTab open(String url, int width, int height) {
        BrowserTab tab = new BrowserTab(url);
        // The default listener shows the OS cursor, which would undo the phone's mouse lock.
        tab.setCursorChangeListener(id -> {});
        tab.useBrowserControls(false);
        tab.setCloseAllowed();
        tab.createImmediately();
        tab.resize(width, height);
        return tab;
    }

    @Override
    public synchronized void onPaint(CefBrowser browser, boolean isPopup, Rectangle[] dirty, ByteBuffer buffer, int width, int height) {
        BufferedImage target = isPopup ? popup : page;
        if (target == null || target.getWidth() != width || target.getHeight() != height) {
            target = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            if (isPopup) {
                popup = target;
            } else {
                page = target;
            }
        }
        int[] pixels = ((DataBufferInt) target.getRaster().getDataBuffer()).getData();
        buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(pixels, 0, width * height);
        frames++;
    }

    @Override
    public synchronized void onPopupShow(CefBrowser browser, boolean show) {
        if (!show) {
            popup = null;
            popupAt = null;
            frames++;
        }
    }

    @Override
    public synchronized void onPopupSize(CefBrowser browser, Rectangle size) {
        popupAt = size;
    }

    synchronized int frames() {
        return frames;
    }

    synchronized void paint(Graphics2D g, int x, int y) {
        if (page != null) {
            g.drawImage(page, x, y, null);
        }
        if (popup != null && popupAt != null) {
            g.drawImage(popup, x + popupAt.x, y + popupAt.y, null);
        }
    }

    /** A copy of what is on screen now, for tab cards and page transitions. */
    synchronized BufferedImage snapshot() {
        if (page == null) {
            return null;
        }
        BufferedImage copy = new BufferedImage(page.getWidth(), page.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(page, 0, 0, null);
        g.dispose();
        return copy;
    }
}
