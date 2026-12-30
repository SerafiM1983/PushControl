package com.serafimApp.pushcontrol.ui.home;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.serafimApp.pushcontrol.DataBaze.DatabaseHelper;
import com.serafimApp.pushcontrol.DataBaze.NotificBD;
import com.serafimApp.pushcontrol.R;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class NotificationsAdapter extends RecyclerView.Adapter<NotificationsAdapter.NotifViewHolder> {

	public interface OnNotificationClickListener {
		void onNotificationClick(NotificBD notification);
	}

	private static final int MAX_IMAGE_DIMENSION = 1024;
	private static final int GENERAL_FEED_MAX_LENGTH = 25;

	private final List<NotificBD> notifications;
	// Флаг для отображения иконки и названия приложения
	private final boolean isGeneralFeed;
	private final ExecutorService imageExecutor = Executors.newSingleThreadExecutor();
	private final Handler mainHandler = new Handler(Looper.getMainLooper());
	private final LruCache<Long, Bitmap> imageCache;
	private volatile boolean released = false;
	private OnNotificationClickListener clickListener;

	public NotificationsAdapter(List<NotificBD> notifications, boolean isGeneralFeed) {
		this.notifications = notifications;
		this.isGeneralFeed = isGeneralFeed;
		int maxSize = (int) Math.max(4L * 1024 * 1024,
				Math.min(Integer.MAX_VALUE, Runtime.getRuntime().maxMemory() / 8));
		imageCache = new LruCache<Long, Bitmap>(maxSize) {
			@Override
			protected int sizeOf(@NonNull Long key, @NonNull Bitmap value) {
				return value.getByteCount();
			}
		};
	}

	public void setOnNotificationClickListener(OnNotificationClickListener listener) {
		this.clickListener = listener;
	}

	@NonNull
	@Override
	public NotifViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
		View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_notification, parent, false);
		return new NotifViewHolder(view);
	}

	@Override
	public void onBindViewHolder(@NonNull NotifViewHolder holder, int position) {
		NotificBD notif = notifications.get(position);
		holder.boundId = notif.getId();
		holder.itemView.setOnClickListener(clickListener == null ? null : v -> {
			// Служебное приветственное сообщение (id = 0) не открываем
			if (notif.getId() > 0) {
				clickListener.onNotificationClick(notif);
			}
		});
		// АБСОЛЮТНЫЙ СБРОС СОСТОЯНИЯ ЯЧЕЙКИ (Защита от багов переиспользования)
		holder.imgAttachment.setImageBitmap(null);
		holder.imgAttachment.setVisibility(View.GONE);
		holder.imageApp.setImageDrawable(null);
		holder.ll.setVisibility(View.GONE);

		// Заполнение базовых полей
		String title = notif.getTitle();
		if (isGeneralFeed) {
			title = truncate(title, GENERAL_FEED_MAX_LENGTH);
		}
		holder.tvTitle.setText(title);
		String text = notif.getText();
		String displayText = "";

		if (text != null) {
			String lowerText = text.toLowerCase(); // Защита от разного регистра (.MP4 / .mp4)

			if (lowerText.contains("clip-") && lowerText.contains(".mp4") && lowerText.contains("screen_recording_")) {
				// Строго клип VK: заменяем текст на красивую строку
				displayText = holder.itemView.getContext().getString(R.string.loading_finish);
			} else {
				// Для всех остальных файлов .mp4 и обычных сообщений — выводим оригинальный текст
				displayText = text;
			}
		}
		if (isGeneralFeed) {
			displayText = truncate(displayText, GENERAL_FEED_MAX_LENGTH);
		}
		holder.tvText.setText(displayText);

		// Дата и время прихода уведомления
		String formattedTime = formatTimestamp(notif.getTimestamp());
		holder.tvTime.setText(formattedTime);
		holder.tvTime.setVisibility(formattedTime.isEmpty() ? View.GONE : View.VISIBLE);

		// если это общяя лента показываем иконку и имя источника
		if (isGeneralFeed) {
			holder.ll.setVisibility(View.VISIBLE);
			holder.imgAttachment.setVisibility(View.GONE);

			PackageManager pm = holder.itemView.getContext().getPackageManager();
			// Получаем Имя
			String pkgName = notif.getPackageName();
			try {
				// Получаем название приложения
				ApplicationInfo appInfo = pm.getApplicationInfo(pkgName, 0);
				String appName = pm.getApplicationLabel(appInfo).toString();
				holder.tvAppName.setText(appName);

				// Получаем иконку
				Drawable appIcon = pm.getApplicationIcon(pkgName);
				holder.imageApp.setImageDrawable(appIcon);
			} catch (PackageManager.NameNotFoundException e) {
				// Если приложение было удалено с телефона
				holder.tvAppName.setText(pkgName);
				holder.imageApp.setImageResource(android.R.drawable.sym_def_app_icon);
			}
		}
		else {
			// ВНУТРИ ЧАТА ПРОГРАММЫ
			holder.ll.setVisibility(View.GONE); // Скрываем шапку приложения

			String currentText = notif.getText();
			byte[] imageBytes = notif.getImage();

			// ЖЕЛЕЗНОЕ УСЛОВИЕ: Картинка показывается ТОЛЬКО если текст содержит маркер фото
			if (currentText != null) {
				if (imageBytes != null && imageBytes.length > 0) {
					Bitmap bitmap = decodeSampledBitmap(imageBytes);
					if (bitmap != null) {
						showImage(holder, bitmap);
					}
				} else if (notif.getId() > 0) {
					// Картинки больше не читаются из БД вместе со списком — грузим лениво в фоне
					Bitmap cached = imageCache.get(notif.getId());
					if (cached != null && !cached.isRecycled()) {
						showImage(holder, cached);
					} else {
						loadImageAsync(holder, notif.getId());
					}
				}
			}
		}
	}

	private void showImage(NotifViewHolder holder, Bitmap bitmap) {
		if (bitmap == null) {
			holder.imgAttachment.setImageBitmap(null);
			holder.imgAttachment.setVisibility(View.GONE);
			return;
		}
		holder.imgAttachment.setVisibility(View.VISIBLE);
		holder.imgAttachment.setImageBitmap(bitmap);
	}

	private void loadImageAsync(final NotifViewHolder holder, final long notifId) {
		if (released || imageExecutor.isShutdown()) return;
		final Context appContext = holder.itemView.getContext().getApplicationContext();
		imageExecutor.execute(new Runnable() {
			@Override
			public void run() {
				if (released) return;
				Bitmap bitmap = imageCache.get(notifId);
				if (bitmap == null || bitmap.isRecycled()) {
					byte[] bytes = null;
					DatabaseHelper helper = new DatabaseHelper(appContext);
					try {
						bytes = helper.getNotificationImage(notifId);
					} catch (Exception e) {
						e.printStackTrace();
					} finally {
						helper.close();
					}
					bitmap = (bytes != null && bytes.length > 0) ? decodeSampledBitmap(bytes) : null;
					if (bitmap != null) {
						imageCache.put(notifId, bitmap);
					}
				}
				final Bitmap result = bitmap;
				mainHandler.post(new Runnable() {
					@Override
					public void run() {
						if (released || result == null || result.isRecycled()) return;
						if (holder.boundId != notifId) return;
						showImage(holder, result);
					}
				});
			}
		});
	}

	private static String truncate(String value, int maxLength) {
		if (value == null) return "";
		if (value.length() <= maxLength) return value;
		return value.substring(0, maxLength - 1) + "…";
	}

	private static String formatTimestamp(String rawTimestamp) {
		if (rawTimestamp == null || rawTimestamp.trim().isEmpty()) return "";
		try {
			SimpleDateFormat input = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
			input.setTimeZone(TimeZone.getTimeZone("UTC"));
			Date date = input.parse(rawTimestamp.trim());
			if (date == null) return rawTimestamp;
			SimpleDateFormat output = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());
			output.setTimeZone(TimeZone.getDefault());
			return output.format(date);
		} catch (ParseException e) {
			return rawTimestamp;
		}
	}

	private static Bitmap decodeSampledBitmap(byte[] bytes) {
		if (bytes == null || bytes.length == 0) return null;
		BitmapFactory.Options bounds = new BitmapFactory.Options();
		bounds.inJustDecodeBounds = true;
		BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
		if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

		int inSampleSize = 1;
		int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
		while (maxSide / inSampleSize > MAX_IMAGE_DIMENSION) {
			inSampleSize *= 2;
		}

		BitmapFactory.Options options = new BitmapFactory.Options();
		options.inSampleSize = Math.max(1, inSampleSize);
		try {
			return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
		} catch (OutOfMemoryError e) {
			return null;
		}
	}

	public void release() {
		released = true;
		if (!imageExecutor.isShutdown()) {
			imageExecutor.shutdownNow();
		}
		imageCache.evictAll();
	}

	@Override
	public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
		super.onDetachedFromRecyclerView(recyclerView);
		release();
	}

	@Override
	public int getItemCount() {
		return notifications.size();
	}

	// Этот метод вызовет активити при свайпе чтобы получить что удалять
	public NotificBD getItemAt(int position) {
		if (position < 0 || position >= notifications.size()) {
			return null;
		}
		return notifications.get(position);
	}

	// Этот метод удалит элемент с экрана
	public void removeItem(int position) {
		notifications.remove(position);
		notifyItemRemoved(position);
		// Здесь можно удалить из базы наверное
	}

	public static class NotifViewHolder extends RecyclerView.ViewHolder {
		TextView tvTitle, tvText, tvAppName, tvTime;
		ImageView imageApp, imgAttachment;
		LinearLayout ll;
		long boundId;

		public NotifViewHolder(@NonNull View itemView) {
			super(itemView);
			tvTitle = itemView.findViewById(R.id.notif_title);
			tvText = itemView.findViewById(R.id.notif_text);
			tvTime = itemView.findViewById(R.id.notif_time);
			tvAppName = itemView.findViewById(R.id.appNameTitle);
			imageApp = itemView.findViewById(R.id.appIconTitle);
			ll = itemView.findViewById(R.id.llAppImageAppName);
			imgAttachment = itemView.findViewById(R.id.img_notification_attachment);
		}
	}
}
