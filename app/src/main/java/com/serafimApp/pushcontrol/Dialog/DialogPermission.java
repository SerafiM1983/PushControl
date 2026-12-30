package com.serafimApp.pushcontrol.Dialog;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.serafimApp.pushcontrol.LogCat;
import com.serafimApp.pushcontrol.R;
import com.serafimApp.pushcontrol.databinding.DialogPermissionBinding;

public class DialogPermission extends DialogFragment {
	// 1. Создаем интерфейс для обработки клика
	public interface OnDialogActionListener {
		void onActionClick(int buttonId);
	}

	private static final String TAG = "DialogPermission";
	private static final String ARG_TEXT = "textResId";
	private static final String ARG_BTN_OFF = "btnOffResId";
	private static final String ARG_BTN_OK = "btnOkResId";

	private OnDialogActionListener actionListener; // Переменная хранит текущее действие
	private DialogPermissionBinding binding;

	LogCat logCat = new LogCat(false); // Отключен лог

	@Nullable
	@Override
	public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
		int textResId = 0;
		int btnOffResId = 0;
		int btnOkResId = 0;
		Bundle args = getArguments();
		if (args != null) {
			textResId = args.getInt(ARG_TEXT, 0);
			btnOffResId = args.getInt(ARG_BTN_OFF, 0);
			btnOkResId = args.getInt(ARG_BTN_OK, 0);
		}

		binding = DialogPermissionBinding.inflate(inflater, container, false);
		if (textResId != 0) {
			binding.titleDialog.setText(ContextCompat.getString(requireContext(), textResId));
		}
		if (btnOffResId != 0) {
			binding.appPermissionOff.setText(ContextCompat.getString(requireContext(), btnOffResId));
		}
		if (btnOkResId != 0) {
			binding.appPermissionOk.setText(ContextCompat.getString(requireContext(), btnOkResId));
		}

		binding.appPermissionOk.setOnClickListener(new View.OnClickListener() {
			@Override
			public void onClick(View view) {
				if (actionListener != null) {
					actionListener.onActionClick(binding.appPermissionOk.getId());
				}
				dismiss(); // Закрываем диалог после клика
			}
		});

		binding.appPermissionOff.setOnClickListener(new View.OnClickListener() {
			@Override
			public void onClick(View view) {
				if (actionListener != null) {
					actionListener.onActionClick(binding.appPermissionOff.getId());
				}
				dismiss(); // Закрываем диалог после клика
			}
		});

		return binding.getRoot();
	}

	@Override
	public void onDestroyView() {
		super.onDestroyView();
		binding = null;
	}

	private void showDialog(FragmentManager fm, int textResId, int btnOffResId, int btnOkResId,
	                        OnDialogActionListener listener) {
		if (fm == null) return;
		Fragment existing = fm.findFragmentByTag(TAG);
		if (existing instanceof DialogPermission && existing != this) {
			((DialogPermission) existing).dismissAllowingStateLoss();
		}
		this.actionListener = listener;
		Bundle args = new Bundle();
		args.putInt(ARG_TEXT, textResId);
		args.putInt(ARG_BTN_OFF, btnOffResId);
		args.putInt(ARG_BTN_OK, btnOkResId);
		setArguments(args);
		show(fm, TAG);
	}

	public void dialogNotificationListenerPermission(FragmentManager fm, OnDialogActionListener listener) {
		showDialog(fm,
				R.string.permission_loads,
				R.string.permission_loads_of_notification_listener,
				R.string.permission_loads_ok_notification_listener,
				listener);
	}

	public void dialogPostNotificationPermission(FragmentManager fm, OnDialogActionListener listener) {
		showDialog(fm,
				R.string.text_dialog_2,
				R.string.permission_loads_of_notification_listener,
				R.string.permission_loads_ok_notification_listener,
				listener);
	}
}
