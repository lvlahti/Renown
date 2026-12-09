package io.nekohasekai.sagernet.renown.ui

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SagerDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Searchable Quick Group Switcher solving upstream ThroneForAndroid issue #191
 * ("Quick access to a group when there are many groups").
 */
object GroupSwitcherDialog {

    fun show(
        context: Context,
        scope: CoroutineScope,
        groups: List<ProxyGroup>,
        currentGroupId: Long,
        onSelect: (Int) -> Unit,
    ) {
        if (groups.isEmpty()) return
        scope.launch {
            val counts = withContext(Dispatchers.IO) {
                val all = SagerDatabase.proxyDao.getAll()
                all.groupingBy { it.groupId }.eachCount()
            }
            val indexed = groups.mapIndexed { idx, group ->
                val count = counts[group.id] ?: 0
                val marker = if (group.id == currentGroupId) "● " else ""
                val badge = if (group.url.isNotBlank()) " [Sub]" else ""
                Triple(idx, "$marker${group.displayName()}$badge ($count)", group.displayName().lowercase())
            }
            openDialog(context, indexed, onSelect)
        }
    }

    private fun openDialog(
        context: Context,
        entries: List<Triple<Int, String, String>>,
        onSelect: (Int) -> Unit,
    ) {
        val density = context.resources.displayMetrics.density
        val pad = (12 * density).toInt()
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        val filter = EditText(context).apply {
            hint = context.getString(R.string.search_apps)
            isSingleLine = true
        }
        val listView = ListView(context)
        root.addView(filter)
        root.addView(listView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (300 * density).toInt()))

        var shown = entries
        val adapter = ArrayAdapter(context, android.R.layout.simple_list_item_1, ArrayList(shown.map { it.second }))
        listView.adapter = adapter

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.quick_groups)
            .setView(root)
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        filter.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString().orEmpty().trim().lowercase()
                shown = if (q.isEmpty()) entries else entries.filter { it.third.contains(q) }
                adapter.clear()
                adapter.addAll(shown.map { it.second })
                adapter.notifyDataSetChanged()
            }
        })

        listView.setOnItemClickListener { _, _, position, _ ->
            if (position in shown.indices) {
                val targetIndex = shown[position].first
                dialog.dismiss()
                onSelect(targetIndex)
            }
        }

        dialog.show()
    }
}
