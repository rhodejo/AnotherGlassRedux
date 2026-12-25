package com.damn.anotherglass.glass.host.navigation;

import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.text.TextUtils;
import android.util.Log;
import android.widget.RemoteViews;

import com.damn.anotherglass.glass.host.HostService;
import com.damn.anotherglass.glass.host.LiveCardMenuActivity;
import com.damn.anotherglass.glass.host.R;
import com.damn.anotherglass.shared.BinaryData;
import com.damn.anotherglass.shared.gps.MapImage;
import com.damn.anotherglass.shared.navigation.NavigationData;
import com.google.android.glass.timeline.LiveCard;

/**
 * Publishes a single navigation {@link LiveCard} that is updated in place as the phone's
 * Maps guidance changes, and unpublished when navigation ends. Mirrors the media card pattern:
 * create once, {@code setViews} to refresh, {@code unpublish} to remove.
 */
public class NavigationCardController {

    private static final String TAG = "NavigationCard";
    private static final String LIVE_CARD_TAG = "Navigation";

    private final HostService service;
    private LiveCard navCard;
    private NavigationData lastData;
    private Bitmap map; // null if there is none, or it is out of date

    public NavigationCardController(HostService service) {
        this.service = service;
    }

    public void onNavigationUpdate(NavigationData data) {
        try {
            if (data == null || !data.isNavigating) {
                Log.d(TAG, "Navigation ended/null -> removing card");
                remove();
                return;
            }

            Log.d(TAG, "Nav update: maneuver=" + data.maneuver + " road=" + data.road + " eta=" + data.eta);

            if (navCard == null) {
                navCard = new LiveCard(service, LIVE_CARD_TAG);
            }

            lastData = data;
            navCard.setViews(buildViews(data));

            if (!navCard.isPublished()) {
                // Every other LiveCard in this app sets an action before publishing; a Glass
                // LiveCard can fail to show without one.
                navCard.setAction(menuAction());
                navCard.publish(LiveCard.PublishMode.REVEAL);
                // Surface it once, when navigation begins, without hijacking the timeline on
                // every later guidance tick.
                navCard.navigate();
                Log.d(TAG, "Nav card published");
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to update navigation card", e);
        }
    }

    /** The map around the phone, it moves more often than the directions change. */
    public void onMapUpdate(MapImage image) {
        if (navCard == null || lastData == null) {
            return; // navigation has ended
        }
        map = image == null ? null : decode(image.image);
        navCard.setViews(buildViews(lastData));
    }

    public void remove() {
        lastData = null;
        map = null;
        if (navCard == null) {
            return;
        }
        try {
            if (navCard.isPublished()) {
                navCard.unpublish();
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to remove navigation card", e);
        }
        navCard = null;
    }

    private PendingIntent menuAction() {
        Intent intent = new Intent(service, LiveCardMenuActivity.class);
        return PendingIntent.getActivity(service, 0, intent, 0);
    }

    private RemoteViews buildViews(NavigationData data) {
        RemoteViews views = new RemoteViews(service.getPackageName(),
                map == null ? R.layout.layout_navigation_card : R.layout.layout_navigation_map_card);
        if (map != null) {
            views.setImageViewBitmap(R.id.map_image, map);
        }
        views.setTextViewText(R.id.nav_maneuver, orEmpty(data.maneuver));
        views.setTextViewText(R.id.nav_road, orEmpty(data.road));
        views.setTextViewText(R.id.nav_eta, orEmpty(data.eta));

        Bitmap icon = decode(data.icon);
        if (icon != null) {
            views.setImageViewBitmap(R.id.nav_icon, icon);
        } else {
            views.setImageViewResource(R.id.nav_icon, R.drawable.ic_navigation_large);
        }
        return views;
    }

    private static CharSequence orEmpty(String s) {
        return TextUtils.isEmpty(s) ? "" : s;
    }

    private static Bitmap decode(BinaryData data) {
        if (data == null || data.bytes == null || data.bytes.length == 0) {
            return null;
        }
        return BitmapFactory.decodeByteArray(data.bytes, 0, data.bytes.length);
    }
}
