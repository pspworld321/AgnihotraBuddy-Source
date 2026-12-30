package app.gahomatherapy.agnihotramitra.activity

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.ArrayAdapter
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.gahomatherapy.agnihotramitra.R
import app.gahomatherapy.agnihotramitra.databinding.ActivityDialogTimeZoneBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.TimeZone

class DialogTimeZone : AppCompatActivity() {

    private lateinit var binding: ActivityDialogTimeZoneBinding
    private var showLessToken = true
    private var searchTextWatcher: TextWatcher? = null

    companion object {
        @Volatile
        private var cachedLessList: List<String>? = null
        @Volatile
        private var cachedMoreList: List<String>? = null
        @Volatile
        private var displayNameToIdMap: Map<String, String>? = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityDialogTimeZoneBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, systemBars.top, 0, systemBars.bottom)
            insets
        }

        showLess()

        binding.button3.setOnClickListener {
            if (showLessToken) {
                binding.button3.setText(R.string.title_show_less)
                showMore()
            } else {
                binding.button3.setText(R.string.title_show_detail)
                showLess()
            }
        }
    }

    private fun showMore() {
        showLessToken = false
        populateTimeZoneList(showLess = false)
    }

    private fun showLess() {
        showLessToken = true
        populateTimeZoneList(showLess = true)
    }

    private fun populateTimeZoneList(showLess: Boolean) {
        CoroutineScope(Dispatchers.Main).launch {
            val tzList = withContext(Dispatchers.Default) {
                prepareTimeZoneData(showLess)
            }

            if (isFinishing || isDestroyed) return@launch

            val adapter = ArrayAdapter<String>(this@DialogTimeZone, android.R.layout.simple_list_item_1)
            adapter.addAll(tzList)
            binding.listviewtimezone.adapter = adapter

            // Set item click listener for timezone selection
            binding.listviewtimezone.setOnItemClickListener { _, _, position, _ ->
                val selected = binding.listviewtimezone.getItemAtPosition(position) as String
                showConfirmationDialog(selected, showLess)
            }

            // Scroll to default timezone — must match the Locale.ENGLISH display name used when building the list
            val defaultTz = TimeZone.getDefault()
            val defaultTzName = if (showLess)
                defaultTz.getDisplayName(false, TimeZone.LONG, Locale.ENGLISH)
            else
                defaultTz.id
            val defaultIndex = tzList.indexOf(defaultTzName)
            if (defaultIndex != -1) {
                binding.listviewtimezone.setSelection(defaultIndex)
            }

            // Replace any existing search filter watcher to avoid duplicate listeners on toggle
            searchTextWatcher?.let { binding.editTextSearch.removeTextChangedListener(it) }
            val watcher = object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    adapter.filter.filter(s)
                }
                override fun afterTextChanged(s: Editable?) {}
            }
            searchTextWatcher = watcher
            binding.editTextSearch.addTextChangedListener(watcher)
        }
    }

    private fun prepareTimeZoneData(showLess: Boolean): List<String> {
        if (showLess && cachedLessList != null) {
            return cachedLessList!!
        }
        if (!showLess && cachedMoreList != null) {
            return cachedMoreList!!
        }

        val tzArray = TimeZone.getAvailableIDs()
        val lessSet = LinkedHashSet<String>()
        val moreSet = LinkedHashSet<String>()
        val nameToId = mutableMapOf<String, String>()

        for (tzId in tzArray) {
            val tz = TimeZone.getTimeZone(tzId)
            // Force Locale.ENGLISH so display names are always English regardless of device language.
            // Without this, a German phone shows "Mitteleuropäische Zeit" which can't be
            // mapped back to a timezone ID and breaks the flow.
            val dName = tz.getDisplayName(false, TimeZone.LONG, Locale.ENGLISH)
            lessSet.add(dName)
            moreSet.add(tzId)
            val existingId = nameToId[dName]
            if (existingId == null || (!existingId.contains("/") && tzId.contains("/"))) {
                nameToId[dName] = tzId
            }
        }

        val sortedLess = lessSet.sorted()
        val sortedMore = moreSet.sorted()

        cachedLessList = sortedLess
        cachedMoreList = sortedMore
        displayNameToIdMap = nameToId

        return if (showLess) sortedLess else sortedMore
    }

    private fun showConfirmationDialog(selected: String, showLess: Boolean) {
        val alertDialog = AlertDialog.Builder(this, R.style.CustomAlertDialog).apply {
            setTitle(R.string.title_confirmtimezone)
            setMessage(selected)
            setPositiveButton(R.string.title_yes) { _, _ ->
                val tzId = if (showLess) {
                    displayNameToIdMap?.get(selected) ?: TimeZone.getDefault().id
                } else {
                    selected
                }

                val resultIntent = Intent().apply {
                    putExtra("tz", tzId)
                    putExtra("tzname", selected)
                }
                setResult(900, resultIntent)
                finish()
            }
            setNegativeButton(R.string.title_cancel, null)
        }
        alertDialog.create().show()
    }
}
