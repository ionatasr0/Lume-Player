package com.interbus.ondaplayer

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutManager
import android.os.Looper
import android.provider.DocumentsContract
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowContentResolver
import java.util.concurrent.LinkedBlockingQueue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class FolderShortcutsTest {
    private lateinit var context: Context
    private lateinit var activity: Activity
    private lateinit var coordinator: FolderShortcuts
    private val events = LinkedBlockingQueue<JSONObject>()
    private var navigations = 0
    private val tree = DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "primary:Music")
    private fun item() = JSONObject().put("name", "Music").put("location", NativeExplorer.treeLocation(tree, "primary:Music"))
    @Before fun start() {
        context = RuntimeEnvironment.getApplication(); activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        context.getSharedPreferences("onda_folder_shortcuts", Context.MODE_PRIVATE).edit().clear().commit()
        val provider = NativeExplorerTest.TreeProvider(); val info = android.content.pm.ProviderInfo(); info.authority = tree.authority
        provider.attachInfo(context, info); ShadowContentResolver.registerProviderInternal(tree.authority, provider)
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION); NativeMusicFiles.rememberTree(context, tree)
        coordinator = FolderShortcuts(activity, object : FolderShortcuts.Listener {
            override fun event(value: JSONObject) { events.add(value) }
            override fun navigationReady() { navigations++ }
        })
    }
    @After fun finish() { coordinator.close(); activity.finish() }
    private fun waitFor(done: () -> Boolean) {
        val end = System.currentTimeMillis() + 5000
        while (!done() && System.currentTimeMillis() < end) { Shadows.shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }
        assertTrue("Coroutine result not delivered", done())
    }
    @Test fun officialPinKeepsExactFolderAcrossCoordinatorRestartAndWarmIntent() {
        coordinator.pin("pin-1", item().toString()); waitFor { events.isNotEmpty() }
        assertEquals("done", events.take().getString("type"))
        val pinned = activity.getSystemService(ShortcutManager::class.java).pinnedShortcuts.single()
        assertEquals(FolderShortcutStore.ACTION, pinned.intent!!.action)
        val id = pinned.intent!!.getStringExtra(FolderShortcutStore.EXTRA)!!
        assertEquals("primary:Music", FolderShortcutStore.get(context, id)!!.getJSONObject("location").getString("documentId"))
        coordinator.open(FolderShortcutStore.intent(context, id)); waitFor { navigations == 1 }
        assertEquals(id, JSONObject(coordinator.consume()).getJSONObject("folder").getString("shortcutId")); assertEquals("", coordinator.consume())
        coordinator.close(); coordinator = FolderShortcuts(activity, object : FolderShortcuts.Listener {
            override fun event(value: JSONObject) { events.add(value) }; override fun navigationReady() { navigations++ }
        })
        coordinator.open(FolderShortcutStore.intent(context, id)); waitFor { navigations == 2 }
        assertFalse(JSONObject(coordinator.consume()).has("error")); assertTrue(NativeMusicFiles.knownByHash(context).isEmpty())
    }
    @Test fun unsupportedLauncherDoesNotClaimThatShortcutWasCreated() {
        Shadows.shadowOf(activity.getSystemService(ShortcutManager::class.java)).setIsRequestPinShortcutSupported(false)
        coordinator.pin("pin-2", item().toString()); waitFor { events.isNotEmpty() }
        assertEquals("error", events.take().getString("type"))
    }
    @Test fun revokedGrantReturnsNamedRecoveryInsteadOfOpeningHome() {
        val folder = item(); val id = FolderShortcutStore.id(folder.getJSONObject("location")); FolderShortcutStore.save(context, id, folder)
        context.contentResolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        coordinator.open(FolderShortcutStore.intent(context, id)); waitFor { navigations == 1 }
        val result = JSONObject(coordinator.consume()); assertTrue(result.getString("error").contains("revogado")); assertEquals(id, result.getJSONObject("folder").getString("shortcutId"))
    }
    @Test fun canonicalIdentityRejectsFilesTraversalAndPreservesDistinctVolumes() {
        val a = JSONObject().put("kind", "media").put("volume", "external_primary").put("path", "Music/")
        assertEquals(FolderShortcutStore.id(a), FolderShortcutStore.id(JSONObject().put("path", "Music/").put("volume", "external_primary").put("kind", "media")))
        assertNotEquals(FolderShortcutStore.id(a), FolderShortcutStore.id(JSONObject(a.toString()).put("volume", "abcd-1234")))
        for (bad in listOf(JSONObject(a.toString()).put("id", 2), JSONObject(a.toString()).put("path", "../Music/"), JSONObject().put("kind", "everything"))) {
            try { ExplorerFolderAccess.canonical(bad); fail("Rejected folder accepted") } catch (_: IllegalArgumentException) { }
        }
        assertNull(FolderShortcutStore.get(context, "../../unknown"))
    }
}
