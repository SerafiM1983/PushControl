package com.serafimApp.pushcontrol.ui.settings;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.appcompat.widget.SearchView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.serafimApp.pushcontrol.Dialog.DialogAppsLoads;
import com.serafimApp.pushcontrol.databinding.FragmentSettingsBinding;

import java.util.ArrayList;
import java.util.List;


public class FragmentSetting extends Fragment {

	private static final String TAG_LOADER = "loader_dialog";

	private FragmentSettingsBinding binding;
	private DialogAppsLoads progressDialog;
	private final Handler mainHandler = new Handler(Looper.getMainLooper());
	private boolean viewDestroyed = false;

	@Nullable
	@Override
	public View onCreateView(@NonNull LayoutInflater inflater,
	                         @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
		viewDestroyed = false;
		binding = FragmentSettingsBinding.inflate(inflater, container, false);

		View root = binding.getRoot();
		// Настраиваем RecyclerView изначально пустым списком
		binding.appRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
		final List<AppModel> emptyList = new ArrayList<>();
		final AppsAdapter appsAdapter = new AppsAdapter(requireContext(), emptyList);
		binding.appRecyclerView.setAdapter(appsAdapter);

		// Убираем восстановленный после поворота старый диалог, чтобы не было дублей
		Fragment existingLoader = getParentFragmentManager().findFragmentByTag(TAG_LOADER);
		if (existingLoader instanceof DialogAppsLoads) {
			((DialogAppsLoads) existingLoader).dismissAllowingStateLoss();
		}

		// 1. Создаем и показываем диалог загрузки
		final DialogAppsLoads loader = new DialogAppsLoads();
		loader.setCancelable(false);
		loader.show(getParentFragmentManager(), TAG_LOADER);
		progressDialog = loader;

		final Context appContext = requireContext().getApplicationContext();

		// 2. Уводим тяжелую операцию в фоновый поток
		new Thread(new Runnable() {
			@Override
			public void run() {
				List<AppModel> result = null;
				try {
					// Предварительный текст
					loader.dilog_massage("Подготовка списка...");

					ListPush listPush = new ListPush();

					// Передаем loader внутрь метода!
					// Теперь сам метод ListPush будет двигать прогресс на экране
					result = listPush.getAppsWithNotifications(appContext, loader);
				} catch (Exception e) {
					e.printStackTrace();
				}

				final List<AppModel> fullList = result;
				// Возвращаемся на главный поток для отображения результатов и закрытия окна
				mainHandler.post(new Runnable() {
					@Override
					public void run() {
						if (viewDestroyed || !isAdded() || binding == null) {
							dismissLoader();
							return;
						}
						if (fullList != null) {
							AppsAdapter newAdapter = new AppsAdapter(requireContext(), fullList);
							binding.appRecyclerView.setAdapter(newAdapter);
							setupSearchView(newAdapter);
						}
						dismissLoader();
					}
				});
			}
		}).start();

		return root;
	}

	private void dismissLoader() {
		if (progressDialog != null && progressDialog.isAdded()) {
			progressDialog.dismissAllowingStateLoss();
		}
		progressDialog = null;
	}

	@Override
	public void onDestroyView() {
		super.onDestroyView();
		viewDestroyed = true;
		dismissLoader();
		binding = null;
	}

	private void launchAppPicker() {
		Intent intent = new Intent(Intent.ACTION_PICK);
	}

	private void setupSearchView(final AppsAdapter adapter) {
		binding.appSearchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
			@Override
			public boolean onQueryTextChange(String s) {
				// Этот метод срабатывает автоматически при вводе каждой буквы
				adapter.filter(s);
				return false;
			}

			@Override
			public boolean onQueryTextSubmit(String s) {
				// Этот метод срабатывает, только если нажать «Поиск» на клавиатуре
				return false;
			}
		});
	}

}
