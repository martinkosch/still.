// SPDX-License-Identifier: AGPL-3.0-or-later
package nodomain.freeyourgadget.gadgetbridge.service.receivers;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.session.MediaSessionManager;
import android.view.KeyEvent;

import org.junit.Test;
import org.mockito.ArgumentCaptor;

import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventMusicControl;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class GBMusicControlReceiverTest extends TestBase {
    @Test
    public void dispatchesMediaKeysWhenMediaSessionAccessIsDenied() {
        final Context context = mock(Context.class);
        final AudioManager audio = mock(AudioManager.class);
        final MediaSessionManager sessions = mock(MediaSessionManager.class);
        when(context.getPackageName()).thenReturn(getContext().getPackageName());
        when(context.getSystemService(Context.AUDIO_SERVICE)).thenReturn(audio);
        when(context.getSystemService(MediaSessionManager.class)).thenReturn(sessions);
        when(sessions.getActiveSessions(any(ComponentName.class))).thenThrow(new SecurityException("Notification access denied"));

        final Intent intent = new Intent(GBMusicControlReceiver.ACTION_MUSICCONTROL)
                .putExtra("event", GBDeviceEventMusicControl.Event.PAUSE.ordinal());
        new GBMusicControlReceiver().onReceive(context, intent);

        verify(sessions).getActiveSessions(any(ComponentName.class));
        final ArgumentCaptor<KeyEvent> keys = ArgumentCaptor.forClass(KeyEvent.class);
        verify(audio, times(2)).dispatchMediaKeyEvent(keys.capture());
        assertEquals(KeyEvent.ACTION_DOWN, keys.getAllValues().get(0).getAction());
        assertEquals(KeyEvent.ACTION_UP, keys.getAllValues().get(1).getAction());
        for (final KeyEvent key : keys.getAllValues()) {
            assertEquals(KeyEvent.KEYCODE_MEDIA_PAUSE, key.getKeyCode());
        }
    }
}
