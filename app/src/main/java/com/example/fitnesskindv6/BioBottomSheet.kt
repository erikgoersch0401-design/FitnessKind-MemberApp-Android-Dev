package com.example.fitnesskindv6

import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class BioBottomSheet : BottomSheetDialogFragment() {

    override fun onStart() {
        super.onStart()
        val dialog = dialog as? BottomSheetDialog
        val bottomSheet = dialog?.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
        if (bottomSheet != null) {
            val behavior = BottomSheetBehavior.from(bottomSheet)
            val displayMetrics = resources.displayMetrics
            val screenHeight = displayMetrics.heightPixels
            behavior.peekHeight = (screenHeight * 0.5).toInt()
            behavior.state = BottomSheetBehavior.STATE_HALF_EXPANDED
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.bottom_bio_change, container, false)

        val etBio = view.findViewById<EditText>(R.id.etBio)
        val tvBioCounter = view.findViewById<TextView>(R.id.tvBioCounter)
        val btnSave = view.findViewById<Button>(R.id.btnSaveBio)

        val sharedPref = requireActivity().getSharedPreferences("user_data", Context.MODE_PRIVATE)
        val currentBio = sharedPref.getString("bio", "")
        etBio.setText(currentBio)
        tvBioCounter.text = "${currentBio?.length ?: 0}/250"

        etBio.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val length = s?.length ?: 0
                tvBioCounter.text = "$length/250"
                
                // Optisches Feedback für Min-Länge (15 Zeichen)
                if (length < 15) {
                    tvBioCounter.setTextColor(android.graphics.Color.RED)
                } else {
                    tvBioCounter.setTextColor(android.graphics.Color.GRAY)
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnSave.setOnClickListener {
            val newBio = etBio.text.toString().trim()
            
            if (newBio.length < 15) {
                Toast.makeText(context, "Die Biografie muss mindestens 15 Zeichen lang sein!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            
            if (newBio.length > 250) {
                Toast.makeText(context, "Biografie ist zu lang!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            sharedPref.edit().putString("bio", newBio).apply()
            
            // Sync with Firestore
            val localDb = AppDatabase.getDatabase(requireContext())
            lifecycleScope.launch {
                try {
                    val user = localDb.userDao().getCurrentUser()
                    if (user != null) {
                        FirebaseFirestore.getInstance()
                            .collection("users")
                            .document(user.username)
                            .update("bio", newBio)
                            .await()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            Toast.makeText(context, "Biografie gespeichert!", Toast.LENGTH_SHORT).show()
            dismiss()
        }

        return view
    }
}