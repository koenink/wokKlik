package dev.freedive

import android.app.SearchManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore
import android.provider.Telephony
import androidx.core.net.toUri
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidHandlerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun androidCanDistinguishTwoQueriesForTheSameActivity() {
        val component = ComponentName(context, ControlActivity::class.java)
        for (action in listOf(Intent.ACTION_SEARCH, Intent.ACTION_WEB_SEARCH)) {
            fun query(topic: String): Intent {
                val request = Intent(action).setComponent(component).putExtra(SearchManager.QUERY, topic)
                val launch = AgentLaunch("Search", context.packageName, Decision.DIRECT, request)
                val intent = requireNotNull(launch.checkedIntent(context))
                assertEquals(component, intent.component)
                assertEquals(topic, intent.getStringExtra(SearchManager.QUERY))
                assertFalse(requireNotNull(intent.identifier).contains(topic))
                assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, intent.flags)
                return intent
            }
            assertFalse(query("rainforest").filterEquals(query("mountains")))
        }
    }

    @Test fun onlyTheRequestedRoleCanUseQuickNavigation() {
        val apps = context.agentDirectory().entries()
        val handler = AndroidHandler.entries.first {
            it != AndroidHandler.MESSAGING && it != AndroidHandler.BROWSER && context.defaultLaunch(it, apps, "") != null
        }
        val role = AgentAction.DefaultApp(handler, true)
        val goal = "Open my ${handler.tool}"
        fun decision(text: String, action: AgentAction.DefaultApp = role) =
            context.agentLaunch(text, action, apps, null, quickHandoff = true)?.decision
        assertEquals(Decision.DIRECT, decision(goal))
        assertEquals(Decision.REVIEW, decision("What is rain?"))
        assertEquals(Decision.REVIEW, decision("hi"))
        assertTrue(AndroidHandler.CONTACTS.isNamedIn("Bring up my address book"))
        assertFalse(AndroidHandler.CAMERA.isNamedIn("Bring up my address book"))
        assertTrue(AndroidHandler.CONTACTS.isNamedIn("打开我的通讯录"))
        assertTrue(AndroidHandler.EMAIL.isNamedIn("Open my email"))
    }

    @Test fun aSettingsHandoffCanUseTheModelsChoiceWithoutPassingTheRequestToAndroid() {
        val goal = "Where do I change how my phone rings?"
        val page = AgentAction.Settings(SettingsPage.SOUND)
        val launch = requireNotNull(context.agentLaunch(goal, page, emptyList(), null, quickHandoff = true))
        assertEquals(Decision.DIRECT, launch.decision)
        assertTrue(launch.systemPage)
        val intent = requireNotNull(launch.checkedIntent(context))
        assertEquals(page.page.action, intent.action)
        assertNull(intent.data)
        assertNull(intent.extras)
        assertEquals(Decision.REVIEW, context.agentLaunch(goal, page, emptyList(), null)?.decision)
    }

    @Test fun aLauncherWithTheSettingsLabelCannotReplaceTheSystemPage() {
        val page = SettingsPage.GENERAL
        val label = context.getString(page.label)
        val decoy = context.agentDirectory().entries().first().copy(label = label)
        val launch = requireNotNull(context.agentLaunch(label, AgentAction.Open(label), listOf(decoy), null))
        assertTrue(launch.systemPage)
        assertNull(launch.app)
        assertEquals(page.action, launch.checkedIntent(context)?.action)
    }

    @Test fun handlersOnlyOpenAppsAndCarryNoUserData() {
        val ids = androidHandlerTools.split(",")
        assertEquals(AndroidHandler.entries.size, ids.distinct().size)
        for (handler in AndroidHandler.entries) {
            val intent = handler.intent()
            assertEquals(handler.tool, ids[handler.ordinal])
            if (handler == AndroidHandler.CAMERA) {
                assertEquals(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA, intent.action)
                assertNull(intent.selector)
            } else {
                assertEquals(Intent.ACTION_MAIN, intent.action)
                val selector = requireNotNull(intent.selector)
                assertEquals(Intent.ACTION_MAIN, selector.action)
                assertEquals(setOf("android.intent.category.APP_${handler.tool.uppercase()}"), selector.categories)
            }
            for (part in listOfNotNull(intent, intent.selector)) {
                assertNull(part.data)
                assertNull(part.extras)
                assertNull(part.clipData)
                assertNull(part.component)
                assertNull(part.`package`)
            }
            assertNull(context.defaultLaunch(handler, emptyList(), "Open ${handler.tool}"))
        }
    }

    @Test fun pinsTheSelectedActivityAndRechecksTheLauncherBeforeDispatch() {
        val apps = context.agentDirectory().entries()
        var checked = 0
        for (handler in AndroidHandler.entries) {
            if (handler == AndroidHandler.BROWSER || handler == AndroidHandler.MESSAGING) continue
            val request = handler.intent()
            val target = request.selector ?: request
            val info = context.packageManager.resolveActivity(target, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
            val app = apps.singleOrNull { it.packageName == info?.packageName }
            val launch = context.defaultLaunch(handler, apps, "")
            if (info == null || app == null || !info.exported || !info.enabled ||
                !info.permission.isNullOrEmpty() || apps.uniqueApp(app.label) != app) {
                assertNull(launch)
                continue
            }
            assertEquals(app, requireNotNull(launch).app)
            assertEquals(Decision.REVIEW, launch.decision)
            assertEquals(Decision.DIRECT, context.defaultLaunch(handler, apps, app.label)?.decision)
            val intent = requireNotNull(launch.checkedIntent(context))
            assertEquals(ComponentName(info.packageName, info.name), intent.component)
            assertEquals(target.action, intent.action)
            assertEquals(target.categories, intent.categories)
            assertNull(intent.selector)
            assertNull(intent.data)
            assertNull(intent.extras)
            assertNull(context.defaultLaunch(handler, listOf(app.copy(uid = -1)), app.label))
            assertNull(context.defaultLaunch(handler, apps + app.copy(packageName = "example.other"), app.label))
            val stale = app.copy(lastUpdateTime = app.lastUpdateTime + 1)
            assertNull(context.defaultLaunch(handler, listOf(stale), app.label)?.checkedIntent(context))
            checked++
        }
        assertTrue("Expected at least one launchable category on the test phone", checked > 0)
    }

    @Test fun systemPreferencesUseLauncherIntentsAndCategoryFallbackAlwaysNeedsReview() {
        val apps = context.agentDirectory().entries()
        val web = Intent(Intent.ACTION_VIEW, "https://".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        val browser = web.resolveActivity(context.packageManager)?.takeIf { resolved ->
            context.packageManager.queryIntentActivities(web, PackageManager.MATCH_DEFAULT_ONLY).any {
                resolved == ComponentName(it.activityInfo.packageName, it.activityInfo.name)
            }
        }
        for ((handler, preferred) in listOf(
            AndroidHandler.BROWSER to browser?.packageName,
            AndroidHandler.MESSAGING to Telephony.Sms.getDefaultSmsPackage(context)
        )) {
            val launch = context.defaultLaunch(handler, apps, "")
            val app = apps.singleOrNull { it.packageName == preferred }
            if (preferred != null && (app == null || apps.uniqueApp(app.label) != app)) {
                assertNull(launch)
                continue
            }
            if (app != null) assertEquals(app, requireNotNull(launch).app)
            if (launch == null) continue
            assertEquals(Decision.REVIEW, launch.decision)
            val intent = requireNotNull(launch.checkedIntent(context))
            val category = requireNotNull(handler.intent().selector)
            val named = context.defaultLaunch(handler, apps, launch.label)
            if (app == null) {
                assertEquals(Decision.REVIEW, named?.decision)
                assertEquals(category.categories, intent.categories)
            } else {
                assertEquals(ComponentName(app.packageName, app.className), intent.component)
                assertEquals(setOf(Intent.CATEGORY_LAUNCHER), intent.categories)
                val other = category.resolveActivity(context.packageManager)?.packageName
                if (other != null && apps.any { it.packageName == other }) {
                    assertEquals(if (other == preferred) Decision.DIRECT else Decision.REVIEW, named?.decision)
                }
                assertNull(context.defaultLaunch(handler, listOf(app.copy(uid = -1)), app.label))
            }
            assertEquals(Intent.ACTION_MAIN, intent.action)
            assertNull(intent.data)
            assertNull(intent.extras)
            assertNull(intent.clipData)
            assertNull(intent.selector)
            assertNull(context.defaultLaunch(handler, apps - requireNotNull(launch.app), launch.label))
        }
    }

    @Test fun aFormerDefaultIsRejectedEvenIfTheOldAppIsStillLaunchable() {
        val apps = context.agentDirectory().entries()
        for (handler in listOf(AndroidHandler.BROWSER, AndroidHandler.MESSAGING)) {
            val current = context.defaultLaunch(handler, apps, "")
            val previous = apps.first { it.packageName != current?.packageName && apps.uniqueApp(it.label) == it }
            val intent = Intent.makeMainActivity(ComponentName(previous.packageName, previous.className))
            val stale = AgentLaunch(previous.label, previous.packageName, Decision.REVIEW, intent, previous, handler = handler)
            assertNull(stale.checkedIntent(context))
            if (current == null) continue
            val actual = requireNotNull(current.checkedIntent(context))
            val alternate = if (actual.hasCategory(Intent.CATEGORY_LAUNCHER)) {
                requireNotNull(handler.intent().selector).categories.orEmpty().single()
            } else Intent.CATEGORY_LAUNCHER
            val changed = Intent(Intent.ACTION_MAIN).setComponent(actual.component).addCategory(alternate)
            val sameActivity = AgentLaunch(current.label, current.packageName, Decision.REVIEW, changed,
                current.app, handler = handler)
            assertNull(sameActivity.checkedIntent(context))
        }
    }
}
