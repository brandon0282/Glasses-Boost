package dev.bws.glassesboost

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Lines copied from the OnePlus log on 2026-12-13 while pressing the glasses' button. */
class SystemEventsTest {
    @Test fun doubleTapToSpotify() = assertEquals("Button: Next track (double tap) → sent to Spotify", SystemEvents.parse(
        "12-13 10:57:09.031 I/MediaSessionService( 3203): tempAllowlistTargetPkgIfPossible callingPackage:com.android.bluetooth targetPackage:com.spotify.music reason:action=ACTION_DOWN;code=KEYCODE_MEDIA_NEXT [WIU] [FGS]"))
    @Test fun keyUpIgnored() = assertNull(SystemEvents.parse(
        "12-13 10:57:09.040 I/MediaSessionService( 3203): tempAllowlistTargetPkgIfPossible callingPackage:com.android.bluetooth targetPackage:com.spotify.music reason:action=ACTION_UP;code=KEYCODE_MEDIA_NEXT [WIU] [FGS]"))
    @Test fun droppedPlay() = assertEquals("Button: Play → dropped by OnePlus (first Play after connecting is ignored)", SystemEvents.parse(
        "12-13 10:53:28.007 W/oplus_btif_rc(31672): [oplus_btif_rc.cc:460] oplus_handle_passthrough_cmd: drop auto play for the first key send(press)"))
    @Test fun longPress() = assertEquals("Glasses (hands-free): Long press → voice assistant request", SystemEvents.parse(
        "12-13 10:53:45.565 D/bt_btif_hf(31672): [btif_hf.cc:416] btif_hf_upstreams_evt: HF Upstream event:BTA_AG_AT_BVRA_EVT(0x12)"))
    @Test fun voiceCommandTarget() = assertEquals("Voice button opened onbrandAUTO", SystemEvents.parse(
        "12-13 10:53:45.639 I/ActivityTaskManager( 3203): START u0 {act=android.intent.action.VOICE_COMMAND flg=0x10000000 xflg=0x4 cmp=dev.bws.onbrandauto/.service.VoiceCommandActivity mCallingUid=1002} with LAUNCH_MULTIPLE from uid 1002"))
}
