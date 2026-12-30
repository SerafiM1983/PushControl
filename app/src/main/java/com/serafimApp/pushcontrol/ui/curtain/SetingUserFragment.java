package com.serafimApp.pushcontrol.ui.curtain;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;

import com.serafimApp.pushcontrol.databinding.FragmentSetingUserBinding;
import com.serafimApp.pushcontrol.utils.ErrorReporter;
import static com.serafimApp.pushcontrol.Constans.PreferencesConstants.USER_JPEG;
import static com.serafimApp.pushcontrol.Constans.PreferencesConstants.PREF_IS_NOTIFIGATION_ENBLE;
import static com.serafimApp.pushcontrol.Constans.PreferencesConstants.PREF_SEND_ERROR_REPORTS;



public class SetingUserFragment extends Fragment {
	private SharedPreferences sPref;
	private FragmentSetingUserBinding binding;


	@Override
	public View onCreateView(LayoutInflater inflater, ViewGroup container,
	                         Bundle savedInstanceState) {
		binding = FragmentSetingUserBinding.inflate(inflater, container, false);
		View getRoot = binding.getRoot();

		sPref = requireContext().getSharedPreferences(PREF_IS_NOTIFIGATION_ENBLE, Context.MODE_PRIVATE);

		binding.cbUserJpg.setChecked(sPref.getBoolean(USER_JPEG, false));

		binding.cbUserJpg.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
			@Override
			public void onCheckedChanged(@NonNull CompoundButton compoundButton, boolean b) {
				sPref.edit()
						.putBoolean(USER_JPEG, b)
						.apply();
			}
		});

		binding.cbSendErrorReports.setChecked(sPref.getBoolean(PREF_SEND_ERROR_REPORTS, true));
		binding.cbSendErrorReports.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
			@Override
			public void onCheckedChanged(@NonNull CompoundButton compoundButton, boolean b) {
				sPref.edit()
						.putBoolean(PREF_SEND_ERROR_REPORTS, b)
						.apply();
				if (!b) {
					ErrorReporter.clearPending(requireContext());
				}
			}
		});

		return getRoot;
	}

	@Override
	public void onDestroyView() {
		super.onDestroyView();
		binding = null;
	}
}