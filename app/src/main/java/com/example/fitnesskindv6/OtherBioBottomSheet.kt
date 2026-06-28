package com.example.fitnesskindv6

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class OtherBioBottomSheet(private val profileName: String, private val bio: String) : BottomSheetDialogFragment() {

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.bottom_other_bio, container, false)

        view.findViewById<TextView>(R.id.tvOtherBioName).text = profileName
        view.findViewById<TextView>(R.id.tvOtherBioText).text = if (bio.isNotEmpty()) bio else "Keine Biografie vorhanden."

        view.findViewById<Button>(R.id.btnOtherBioClose).setOnClickListener {
            dismiss()
        }

        return view
    }
}