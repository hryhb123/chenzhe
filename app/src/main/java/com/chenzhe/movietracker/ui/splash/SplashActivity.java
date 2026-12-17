package com.chenzhe.movietracker.ui.splash;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import com.chenzhe.movietracker.MainActivity;
import com.chenzhe.movietracker.R;

/**
 * 开场动画：场记板"啪"两声合板 → 板身受震弹一下 → 标题与标语浮现 → 淡出进首页。
 * <p>
 * 全程 ObjectAnimator 代码驱动（不依赖属性动画 XML，minSdk 兼容无忧）；
 * 主题 windowBackground 就是开场背景图，冷启动第一帧即深色，无白屏闪烁。
 * 返回键可跳过动画直达首页；所有回调在 onDestroy 统一清理，不泄漏。
 */
public class SplashActivity extends AppCompatActivity {

    /** 文本停留时长，保证"动画好看但不挡路"（总时长约 1.9s）。 */
    private static final long HOLD_AFTER_TITLE_MS = 750L;
    private static final long FADE_OUT_MS = 280L;

    /** 调试用倍速/延长（截图取证方便），正常启动恒为 1/0。 */
    private float speed = 1f;
    private long holdExtraMs = 0L;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private View root;
    private ImageView arm;
    private ImageView board;
    private TextView title;
    private TextView slogan;
    private TextView credit;

    private boolean navigating;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        speed = Math.max(1f, getIntent().getFloatExtra("speed", 1f));
        holdExtraMs = Math.max(0L, getIntent().getLongExtra("hold_ms", 0L));

        root = findViewById(R.id.splash_root);
        arm = findViewById(R.id.splash_arm);
        board = findViewById(R.id.splash_board);
        title = findViewById(R.id.splash_title);
        slogan = findViewById(R.id.splash_slogan);
        credit = findViewById(R.id.splash_credit);

        // 布局完成后才有高度，post 保证 pivot 设置时拿到的尺寸是对的
        root.post(this::startIntro);

        // targetSdk 36+ 预测式返回：必须走 dispatcher，onBackPressed 覆写不再被调用
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!navigating) {
                    navigating = true;
                    handler.removeCallbacksAndMessages(null);
                    goMain();
                }
            }
        });
    }

    private void startIntro() {
        if (isFinishing()) {
            return;
        }
        // 合页在拍板左下角
        arm.setPivotX(0f);
        arm.setPivotY(arm.getHeight());
        board.setPivotX(board.getWidth() / 2f);
        board.setPivotY(board.getHeight() / 2f);

        float openAngle = -28f;
        arm.setRotation(openAngle);
        title.setTranslationY(dp(22f));
        slogan.setTranslationY(dp(22f));

        // 第一拍：干脆落下
        ObjectAnimator clap1 = rotation(openAngle, 0f, ms(130L),
                new android.view.animation.DecelerateInterpolator());
        // 弹起一半
        ObjectAnimator bounce = rotation(0f, -14f, ms(90L),
                new android.view.animation.AccelerateInterpolator());
        // 第二拍：带过冲合死
        ObjectAnimator clap2 = rotation(-14f, 0f, ms(160L),
                new android.view.animation.OvershootInterpolator(2.2f));

        clap2.addListener(new Animator.AnimatorListener() {
            @Override public void onAnimationStart(Animator a) { }
            @Override public void onAnimationEnd(Animator a) {
                boardShake();
                showTexts();
            }
            @Override public void onAnimationCancel(Animator a) { }
            @Override public void onAnimationRepeat(Animator a) { }
        });

        AnimatorSet claps = new AnimatorSet();
        claps.playSequentially(clap1, bounce, clap2);
        claps.start();
    }

    /** 合板震动：板身轻微弹跳，模拟被拍到的感觉。 */
    private void boardShake() {
        PropertyValuesHolder sx = PropertyValuesHolder.ofFloat("scaleX", 1f, 1.045f, 0.99f, 1f);
        PropertyValuesHolder sy = PropertyValuesHolder.ofFloat("scaleY", 1f, 0.96f, 1.01f, 1f);
        ObjectAnimator shake = ObjectAnimator.ofPropertyValuesHolder(board, sx, sy);
        shake.setDuration(ms(220L));
        shake.start();
    }

    /** 标题、标语依次浮现，之后短暂停留再淡出跳转。 */
    private void showTexts() {
        fade(title, ms(340L), 0L);
        fade(slogan, ms(340L), ms(140L));
        fade(credit, ms(400L), ms(420L));
        handler.postDelayed(this::fadeOutAndGo, ms(340L) + HOLD_AFTER_TITLE_MS + holdExtraMs);
    }

    private void fade(View v, long duration, long delay) {
        v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delay)
                .setDuration(duration)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f))
                .start();
    }

    private void fadeOutAndGo() {
        if (navigating || isFinishing()) {
            return;
        }
        navigating = true;
        root.animate()
                .alpha(0f)
                .setDuration(ms(FADE_OUT_MS))
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(this::goMain)
                .start();
    }

    private void goMain() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
        overridePendingTransition(R.anim.splash_fade_in, R.anim.splash_fade_out);
    }

    private ObjectAnimator rotation(float from, float to, long duration,
                                    android.view.animation.Interpolator interpolator) {
        ObjectAnimator a = ObjectAnimator.ofFloat(arm, View.ROTATION, from, to);
        a.setDuration(duration);
        a.setInterpolator(interpolator);
        return a;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private long ms(long value) {
        return (long) (value * speed);
    }
}
