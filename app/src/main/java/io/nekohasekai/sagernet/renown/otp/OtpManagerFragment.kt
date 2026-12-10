package io.nekohasekai.sagernet.renown.otp

import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.ktx.dp2px
import io.nekohasekai.sagernet.ktx.snackbar
import io.nekohasekai.sagernet.ui.ToolbarFragment
import io.nekohasekai.sagernet.widget.applyListInsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Native Android port of Throne Desktop's OTP Manager (`dialog_otp_manager.ui`).
 * Displays live RFC 6238 TOTP / RFC 4226 HOTP codes with 1-tap copy and `{{otp:Name}}` VPN auth integration.
 */
class OtpManagerFragment : ToolbarFragment(R.layout.layout_otp_manager), Toolbar.OnMenuItemClickListener {

    private companion object {
        const val MENU_ADD = 101
        const val MENU_IMPORT_URI = 102
    }

    private lateinit var recycler: RecyclerView
    private lateinit var emptyView: TextView
    private val adapter = OtpAdapter()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        toolbar?.apply {
            setTitle(R.string.menu_otp_manager)
            menu.clear()
            menu.add(Menu.NONE, MENU_ADD, Menu.NONE, R.string.otp_add)
                .setIcon(R.drawable.ic_action_note_add)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            menu.add(Menu.NONE, MENU_IMPORT_URI, Menu.NONE, R.string.otp_import_uri)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
            setOnMenuItemClickListener(this@OtpManagerFragment)
        }

        recycler = view.findViewById(R.id.otp_list)
        emptyView = view.findViewById(R.id.otp_empty)
        recycler.layoutManager = LinearLayoutManager(requireContext())
        recycler.adapter = adapter
        recycler.applyListInsets()

        reloadAccounts()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) {
                    adapter.tick()
                    delay(1000L)
                }
            }
        }
    }

    private fun reloadAccounts() {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val loaded = try {
                withContext(Dispatchers.IO) { OtpStore.load(ctx) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                snackbar(R.string.otp_store_error).show()
                return@launch
            }
            adapter.submit(loaded)
            emptyView.isVisible = loaded.isEmpty()
            recycler.isVisible = loaded.isNotEmpty()
        }
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        return when (item.itemId) {
            MENU_ADD -> {
                showAddDialog()
                true
            }
            MENU_IMPORT_URI -> {
                showImportUriDialog()
                true
            }
            else -> false
        }
    }

    private fun showAddDialog() {
        val ctx = requireContext()
        val pad = dp2px(16)
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp2px(8), pad, 0)
        }
        val nameInput = EditText(ctx).apply {
            hint = getString(R.string.otp_name)
            inputType = InputType.TYPE_CLASS_TEXT
        }
        val issuerInput = EditText(ctx).apply {
            hint = getString(R.string.otp_issuer)
            inputType = InputType.TYPE_CLASS_TEXT
        }
        val secretInput = EditText(ctx).apply {
            hint = getString(R.string.otp_secret)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        val periodInput = EditText(ctx).apply {
            hint = getString(R.string.otp_period)
            setText("30")
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        container.addView(nameInput)
        container.addView(issuerInput)
        container.addView(secretInput)
        container.addView(periodInput)

        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.otp_add)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = nameInput.text.toString().trim().ifEmpty { "OTP" }
                val issuer = issuerInput.text.toString().trim()
                val secret = secretInput.text.toString().trim()
                val period = periodInput.text.toString().toIntOrNull()?.coerceIn(10, 300) ?: 30
                if (!TotpGenerator.isValidBase32(secret)) {
                    snackbar(R.string.otp_invalid_secret).show()
                    return@setPositiveButton
                }
                val entry = TotpGenerator.OtpAccount(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    issuer = issuer,
                    secret = secret,
                    period = period,
                )
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) { OtpStore.add(ctx, entry) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        snackbar(R.string.otp_store_error).show()
                        return@launch
                    }
                    reloadAccounts()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showImportUriDialog() {
        val ctx = requireContext()
        val pad = dp2px(16)
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp2px(8), pad, 0)
        }
        val uriInput = EditText(ctx).apply {
            hint = "otpauth://totp/..."
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        container.addView(uriInput)

        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.otp_import_uri)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val raw = uriInput.text.toString().trim()
                val parsed = runCatching {
                    TotpGenerator.parseOtpAuthUri(raw) { UUID.randomUUID().toString() }
                }.getOrNull()
                if (parsed == null) {
                    snackbar(R.string.otp_invalid_uri).show()
                    return@setPositiveButton
                }
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) { OtpStore.add(ctx, parsed) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        snackbar(R.string.otp_store_error).show()
                        return@launch
                    }
                    reloadAccounts()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmDelete(account: TotpGenerator.OtpAccount) {
        val ctx = requireContext()
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.delete)
            .setMessage(getString(R.string.otp_delete_confirm, account.name))
            .setPositiveButton(R.string.delete) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) { OtpStore.delete(ctx, account.id) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        snackbar(R.string.otp_store_error).show()
                        return@launch
                    }
                    reloadAccounts()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private inner class OtpAdapter : RecyclerView.Adapter<OtpAdapter.Holder>() {
        private var items: List<TotpGenerator.OtpAccount> = emptyList()

        fun submit(list: List<TotpGenerator.OtpAccount>) {
            items = list
            notifyDataSetChanged()
        }

        fun tick() {
            if (items.isNotEmpty()) notifyItemRangeChanged(0, items.size)
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_otp_entry, parent, false)
            return Holder(v)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.bind(items[position])
        }

        inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val title: TextView = itemView.findViewById(R.id.otp_title)
            private val subtitle: TextView = itemView.findViewById(R.id.otp_subtitle)
            private val codeView: TextView = itemView.findViewById(R.id.otp_code)
            private val progress: LinearProgressIndicator = itemView.findViewById(R.id.otp_progress)
            private val remainingView: TextView = itemView.findViewById(R.id.otp_remaining)
            private val deleteBtn: ImageButton = itemView.findViewById(R.id.otp_delete)

            fun bind(account: TotpGenerator.OtpAccount) {
                title.text = account.name
                val subParts = buildList {
                    if (account.issuer.isNotBlank()) add(account.issuer)
                    add("{{otp:${account.name}}}")
                }
                subtitle.text = subParts.joinToString(" · ")

                val nowSec = System.currentTimeMillis() / 1000L
                val rawCode = runCatching { TotpGenerator.generateCode(account, nowSec) }.getOrDefault("------")
                codeView.text = if (rawCode.length == 6) {
                    "${rawCode.substring(0, 3)} ${rawCode.substring(3)}"
                } else {
                    rawCode
                }

                if (account.type == TotpGenerator.Type.TOTP) {
                    val rem = TotpGenerator.remainingSeconds(account.period, nowSec)
                    progress.isVisible = true
                    progress.max = account.period
                    progress.progress = rem
                    remainingView.text = "${rem}s"
                } else {
                    progress.isVisible = false
                    remainingView.text = "#${account.counter}"
                }

                itemView.setOnClickListener {
                    // Generate at tap time so a recycled row never copies an expired code.
                    val code = runCatching {
                        TotpGenerator.generateCode(account, System.currentTimeMillis() / 1000L)
                    }.getOrNull() ?: return@setOnClickListener
                    if (!SagerNet.trySetPrimaryClip(code)) return@setOnClickListener
                    snackbar(R.string.otp_copied).show()
                    if (account.type == TotpGenerator.Type.HOTP) {
                        val ctx = itemView.context
                        viewLifecycleOwner.lifecycleScope.launch {
                            try {
                        withContext(Dispatchers.IO) { OtpStore.incrementCounter(ctx, account.id) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        snackbar(R.string.otp_store_error).show()
                        return@launch
                    }
                            reloadAccounts()
                        }
                    }
                }
                deleteBtn.setOnClickListener { confirmDelete(account) }
            }
        }
    }
}
