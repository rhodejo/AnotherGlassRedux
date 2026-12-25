package com.damn.anotherglass.glass.host;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import androidx.annotation.Nullable;
import android.view.Menu;
import android.view.MenuItem;

/**
 * A transparent {@link Activity} displaying a "Hide" options menu to remove the {@link LiveCard}.
 */
public class BroadcastingStopMenuActivity extends Activity {

    private Intent broadcastIntent;

    public static PendingIntent createIntent(Context context, Intent intent) {
        Intent menuIntent = new Intent(context, BroadcastingStopMenuActivity.class);
        menuIntent.putExtra("intent", intent);
        return PendingIntent.getActivity(context, (int) System.currentTimeMillis(), menuIntent, 0);
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        // Open the options menu right away.
        openOptionsMenu();
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        broadcastIntent = getIntent().getParcelableExtra("intent");
        if(null == broadcastIntent){
            finish();
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.ongoing_card, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_hide) {
            sendBroadcast(broadcastIntent);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public void onOptionsMenuClosed(Menu menu) {
        super.onOptionsMenuClosed(menu);
        // Nothing else to do, finish the Activity.
        finish();
    }
}
