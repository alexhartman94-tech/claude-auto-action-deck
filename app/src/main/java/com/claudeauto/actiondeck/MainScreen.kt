package com.claudeauto.actiondeck

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.ParkedOnlyOnClickListener
import androidx.car.app.model.Row
import androidx.car.app.model.SectionedItemList
import androidx.car.app.model.Tab
import androidx.car.app.model.TabContents
import androidx.car.app.model.TabTemplate
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.Executors

/** A parked-only block of rows under a header. */
data class Section(val header: String, val rows: List<Row>)

/**
 * v2 root: one TabTemplate with Family, Business and Capture.
 * Driving: each tab is its short list (max 4 rows, top row first, never hidden).
 * Parked: the same list plus that tab's detail sections. The moment the car moves, the next
 * refresh drops back to the driving list. onGetTemplate only reads cached data.
 */
class MainScreen(carContext: CarContext) : Screen(carContext), DefaultLifecycleObserver {

    private val prefs = carContext.getSharedPreferences("ui", Context.MODE_PRIVATE)
    private var activeTab = prefs.getString("tab", TAB_FAMILY) ?: TAB_FAMILY

    private val family = FamilyTab(this)
    private val business = BusinessTab(this)
    private val capture = CaptureTab(this)
    private val drive = DriveMode(carContext) { invalidate() }
    /** DashDeck's own media player (briefing + voice notes play in Google's player screen). */
    val media = MediaLink(carContext) { invalidate() }

    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    @Volatile private var today = Today(hasCalendarAccess = true)
    @Volatile private var contact: JobContact? = null

    /** Once a minute: re-read the calendar (off the main thread), then redraw countdowns. */
    private val minuteTick = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 60_000L - (System.currentTimeMillis() % 60_000L) + 250L)
        }
    }

    init {
        lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        drive.start()
        business.start()
        handler.post(minuteTick)
    }

    override fun onResume(owner: LifecycleOwner) {
        invalidate() // back from the preset list: show the new state
    }

    override fun onStop(owner: LifecycleOwner) {
        handler.removeCallbacks(minuteTick)
        drive.stop()
        business.stop()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        business.briefing.shutdown()
        media.release()
        capture.recorder.shutdown()
        io.shutdown()
    }

    /** Opens Google's player screen for whatever DashDeck is playing. */
    fun openPlayer() = screenManager.push(PlaybackScreen(carContext))

    private fun refresh() {
        io.execute {
            val t = CalendarSource.load(carContext)
            val target = Jobs.dispatchTarget(t.jobs, System.currentTimeMillis())
            val c = target?.let { CalendarSource.contactFor(carContext, it) }
            handler.post {
                today = t
                contact = c
                invalidate()
            }
        }
    }

    override fun onGetTemplate(): Template {
        val notesToday = capture.store.today().size
        val (driving, parked) = when (activeTab) {
            TAB_BUSINESS -> business.rows(today, contact, notesToday) to
                { business.parkedSections(today, contact, notesToday) }
            TAB_CAPTURE -> capture.rows() to { capture.parkedSections() }
            else -> family.rows() to { family.parkedSections(today) }
        }
        val content = listTemplate(driving, if (drive.isParked) parked() else emptyList())

        return TabTemplate.Builder(object : TabTemplate.TabCallback {
            override fun onTabSelected(tabContentId: String) {
                activeTab = tabContentId
                prefs.edit().putString("tab", tabContentId).apply()
                invalidate()
            }
        })
            .setHeaderAction(Action.APP_ICON)
            .addTab(tab(TAB_FAMILY, "Family", R.drawable.ic_family))
            .addTab(tab(TAB_BUSINESS, "Business", R.drawable.ic_work))
            .addTab(tab(TAB_CAPTURE, "Capture", R.drawable.ic_mic))
            .setTabContents(TabContents.Builder(content).build())
            .setActiveTabContentId(activeTab)
            .build()
    }

    private fun tab(id: String, title: String, icon: Int) =
        Tab.Builder().setContentId(id).setTitle(title).setIcon(carContext.icon(icon)).build()

    /** Driving list alone, or (parked) the driving list first, then detail sections, within the host's row limit. */
    private fun listTemplate(driving: List<Row>, sections: List<Section>): ListTemplate {
        val b = ListTemplate.Builder()
        if (sections.isEmpty()) {
            return b.setSingleList(ItemList.Builder().apply { driving.forEach { addItem(it) } }.build()).build()
        }
        var budget = rowLimit() - driving.size
        b.addSectionedList(SectionedItemList.create(ItemList.Builder().apply { driving.forEach { addItem(it) } }.build(), "Now"))
        for (s in sections) {
            if (budget <= 0) break
            val rows = s.rows.take(budget)
            budget -= rows.size
            b.addSectionedList(SectionedItemList.create(ItemList.Builder().apply { rows.forEach { addItem(it) } }.build(), s.header))
        }
        return b.build()
    }

    private fun rowLimit(): Int = try {
        carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
    } catch (e: Exception) {
        6
    }

    /** "Navigate" rows only work in Park: the host enforces it and shows its own message while moving. */
    fun navigateRow(text: String, address: String): Row = Row.Builder()
        .setTitle("Navigate")
        .addText(text)
        .setImage(carContext.icon(R.drawable.ic_navigate))
        .setOnClickListener(ParkedOnlyOnClickListener.create {
            carContext.startCarApp(Intent(CarContext.ACTION_NAVIGATE, Uri.parse("geo:0,0?q=" + Uri.encode(address))))
        })
        .build()

    fun sendOrWarn(action: String, extras: Map<String, String> = emptyMap()): Boolean {
        val ok = TaskerBridge.send(carContext, action, extras)
        if (!ok) CarToast.makeText(carContext, TaskerBridge.NOT_INSTALLED_MESSAGE, CarToast.LENGTH_LONG).show()
        return ok
    }

    companion object {
        const val TAB_FAMILY = "family"
        const val TAB_BUSINESS = "business"
        const val TAB_CAPTURE = "capture"
    }
}
