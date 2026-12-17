/*

 AsteraGram: profile banner screen, ported from Telegyou.

 Licensed under the GNU GPL v. 3 or later.

*/

package com.asteragram.messenger.banner.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.asteragram.messenger.banner.BannerNet;
import com.asteragram.messenger.banner.BannerVideo;
import com.asteragram.messenger.banner.ProfileBanner;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;

import java.io.File;
import java.io.InputStream;

public class ProfileBannerActivity extends BaseFragment {

    private static final int PICK_PHOTO = 7741;
    private static final int PICK_VIDEO = 7742;

    private LinearLayout content;
    private boolean busy;

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.AsteraProfileBanner));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        FrameLayout frame = new FrameLayout(context);
        frame.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundGray));
        ScrollView scroll = new ScrollView(context);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        frame.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        fragmentView = frame;
        rebuild();
        return fragmentView;
    }

    private void rebuild() {
        if (content == null) {
            return;
        }
        Context context = content.getContext();
        content.removeAllViews();

        Bitmap banner = ProfileBanner.get();
        boolean video = ProfileBanner.hasVideo();

        FrameLayout stage = new FrameLayout(context);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{
                getThemedColor(Theme.key_featuredStickers_addButton),
                Theme.adaptHSV(getThemedColor(Theme.key_featuredStickers_addButton), 0.05f, -0.25f)
        });
        bg.setCornerRadius(dp(18));
        stage.setBackground(bg);
        stage.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(18));
            }
        });
        stage.setClipToOutline(true);
        if (banner != null) {
            ImageView iv = new ImageView(context);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(banner);
            iv.setColorFilter(0x56000000, PorterDuff.Mode.SRC_ATOP);
            stage.addView(iv, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        }
        TextView label = new TextView(context);
        label.setText(getString(banner == null ? R.string.AsteraBannerPreviewEmpty : video ? R.string.AsteraBannerPreviewVideo : R.string.AsteraBannerPreview));
        label.setTextColor(Color.WHITE);
        label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        label.setTypeface(AndroidUtilities.bold());
        label.setGravity(Gravity.CENTER);
        label.setPadding(dp(16), 0, dp(16), 0);
        label.setShadowLayer(dp(4), 0, dp(1), 0x99000000);
        stage.addView(label, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));
        content.addView(stage, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 200));

        ButtonWithCounterView photoButton = new ButtonWithCounterView(context, getResourceProvider());
        photoButton.setText(getString(busy ? R.string.AsteraBannerWait : banner == null ? R.string.AsteraBannerPickPhoto : R.string.AsteraBannerPickOtherPhoto), false);
        photoButton.setOnClickListener(v -> {
            if (busy) {
                return;
            }
            confirm(getString(R.string.AsteraBannerPhotoConfirm), getString(R.string.AsteraBannerPickPhoto), () -> pick("image/*", PICK_PHOTO));
        });
        content.addView(photoButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 16, 0, 0));

        ButtonWithCounterView videoButton = new ButtonWithCounterView(context, getResourceProvider());
        videoButton.setText(getString(busy ? R.string.AsteraBannerWait : video ? R.string.AsteraBannerPickOtherVideo : R.string.AsteraBannerPickVideo), false);
        videoButton.setOnClickListener(v -> {
            if (busy) {
                return;
            }
            confirm(LocaleController.formatString(R.string.AsteraBannerVideoConfirm, (int) (BannerVideo.MAX_DURATION_MS / 1000)),
                    getString(R.string.AsteraBannerPickVideo), () -> pick("video/*", PICK_VIDEO));
        });
        content.addView(videoButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 10, 0, 0));

        if (banner != null) {
            TextView remove = new TextView(context);
            remove.setText(getString(R.string.AsteraBannerRemove));
            remove.setTextColor(getThemedColor(Theme.key_text_RedRegular));
            remove.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            remove.setTypeface(AndroidUtilities.bold());
            remove.setGravity(Gravity.CENTER);
            remove.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(12), getThemedColor(Theme.key_windowBackgroundWhite), Theme.multAlpha(getThemedColor(Theme.key_text_RedRegular), 0.12f)));
            remove.setOnClickListener(v -> {
                if (busy) {
                    return;
                }
                if (BannerNet.published(currentAccount)) {
                    sync(false, true);
                } else {
                    ProfileBanner.remove();
                    rebuild();
                }
            });
            content.addView(remove, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 10, 0, 0));
        }

        TextView info = new TextView(context);
        info.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText4));
        info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        info.setGravity(Gravity.CENTER_HORIZONTAL);
        info.setText(getString(banner != null && !BannerNet.published(currentAccount) ? R.string.AsteraBannerUploading : R.string.AsteraBannerInfo));
        content.addView(info, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 8, 14, 8, 0));
    }

    private void confirm(String message, String button, Runnable action) {
        if (getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(getString(R.string.AsteraProfileBanner));
        builder.setMessage(message);
        builder.setPositiveButton(button, (dialog, which) -> action.run());
        builder.setNegativeButton(getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    private void pick(String type, int requestCode) {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType(type);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i, requestCode);
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    private void toast(String text) {
        if (getParentActivity() != null && text != null) {
            Toast.makeText(getParentActivity(), text, Toast.LENGTH_LONG).show();
        }
    }

    private void sync(final boolean publish, final boolean removeLocal) {
        if (busy) {
            return;
        }
        busy = true;
        rebuild();
        Utilities.Callback<String> done = error -> {
            busy = false;
            if (error == null && removeLocal) {
                ProfileBanner.remove();
            }
            toast(error != null ? error : getString(publish ? R.string.AsteraBannerDone : R.string.AsteraBannerRemoved));
            rebuild();
        };
        if (publish) {
            BannerNet.publish(currentAccount, done);
        } else {
            BannerNet.unpublish(currentAccount, done);
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode != PICK_PHOTO && requestCode != PICK_VIDEO) {
            return;
        }
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final Uri uri = data.getData();
        if (requestCode == PICK_PHOTO) {
            Utilities.globalQueue.postRunnable(() -> {
                boolean ok = false;
                try {
                    ok = ProfileBanner.savePhoto(ImageLoader.loadBitmap(null, uri, 1440, 1440, true));
                } catch (Throwable t) {
                    FileLog.e(t);
                }
                final boolean saved = ok;
                AndroidUtilities.runOnUIThread(() -> {
                    if (!saved) {
                        toast(getString(R.string.AsteraBannerErrorPhoto));
                        rebuild();
                        return;
                    }
                    // the banner is always public: publish right after picking
                    sync(true, false);
                });
            });
        } else {
            Utilities.globalQueue.postRunnable(() -> {
                String error = null;
                File tmp = new File(ApplicationLoader.applicationContext.getCacheDir(), "asteragram_banner_pick.mp4");
                try {
                    try (InputStream in = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri)) {
                        if (in == null || !AndroidUtilities.copyFile(in, tmp)) {
                            error = getString(R.string.AsteraBannerErrorVideo);
                        }
                    }
                    if (error == null) {
                        error = BannerVideo.validate(tmp);
                    }
                    if (error == null && !ProfileBanner.saveVideo(tmp)) {
                        error = getString(R.string.AsteraBannerErrorVideo);
                    }
                } catch (Throwable t) {
                    FileLog.e(t);
                    error = getString(R.string.AsteraBannerErrorVideo);
                } finally {
                    tmp.delete();
                }
                final String err = error;
                AndroidUtilities.runOnUIThread(() -> {
                    if (err != null) {
                        toast(err);
                        rebuild();
                        return;
                    }
                    sync(true, false);
                });
            });
        }
    }
}
