package com.shuyu.gsyvideoplayer.player;

import com.shuyu.gsyvideoplayer.model.GSYModel;

import tv.danmaku.ijk.media.player.IMediaPlayer;

/**
 * 播放器差异管理接口
 Created by guoshuyu on 2018/1/11.
 */

public abstract class BasePlayerManager implements IPlayerManager {

    protected IPlayerInitSuccessListener mPlayerInitSuccessListener;

    public IPlayerInitSuccessListener getPlayerPreparedSuccessListener() {
        return mPlayerInitSuccessListener;
    }

    public void setPlayerInitSuccessListener(IPlayerInitSuccessListener listener) {
        this.mPlayerInitSuccessListener = listener;
    }

    protected void initSuccess(GSYModel gsyModel) {
        if (mPlayerInitSuccessListener != null) {
            mPlayerInitSuccessListener.onPlayerInitSuccess(initializationPlayer(), gsyModel);
        }
    }

    protected IMediaPlayer initializationPlayer() {
        return getMediaPlayer();
    }

    /**
     * 16.0.0: 会话持有目标声道。内核只能写入当前绑定，静音和焦点衰减只作用于输出。
     * 音量命令在内核所属线程执行。跨线程快照一次读取不可变的左右声道对。
     */
    public abstract static class WithVolume extends BasePlayerManager {
        private static final class Levels {
            final float left, right;
            final boolean managed;

            Levels(float left, float right, boolean managed) {
                this.left = left;
                this.right = right;
                this.managed = managed;
            }
        }

        public static final class Target {
            private volatile Levels levels;

            public void copyFrom(Target source) {
                levels = source.levels;
            }

            public Target snapshot() {
                Target copy = new Target();
                copy.levels = levels;
                return copy;
            }
        }

        /** 保留具体播放器类型。业务写入走目标音量，策略输出直接写入内核，不能反向覆盖目标。 */
        public interface Controlled {
            void setVolumeManager(WithVolume manager);
            void setOutputVolume(float left, float right);
        }

        private volatile Target target = new Target();
        private boolean muted, ducked, outputMuted;
        private Levels appliedLevels;
        private float gainLeft = 1f, gainRight = 1f;

        /** 17.0.0. Controller gain never writes back into the user or initialization target. */
        public final void setOutputGain(boolean mute, float left, float right) {
            if (appliedLevels == target.levels && outputMuted == mute && gainLeft == left && gainRight == right) return;
            outputMuted = mute;
            gainLeft = left;
            gainRight = right;
            if (getMediaPlayer() != null) writeVolume();
        }

        @Override
        protected void initSuccess(GSYModel model) {
            IMediaPlayer player = getMediaPlayer();
            if (player instanceof Controlled) ((Controlled) player).setVolumeManager(this);
            if (outputMuted || gainLeft != 1f || gainRight != 1f || target.levels != null) writeVolume();
            super.initSuccess(model);
        }

        public final void bindVolume(Target target, boolean mute, boolean duck) {
            boolean restore = target.levels != null;
            if (!restore) target.levels = this.target.levels;
            boolean changed = muted != mute || ducked != duck;
            this.target = target;
            muted = mute;
            ducked = duck;
            // 刚刚通过初始化回调写入的值已生效，首次绑定不重复写一次。
            if ((restore || changed || mute || duck) && getMediaPlayer() != null) writeVolume();
        }

        /** 同一会话的软解回退也会更换内核。旧引用不再有权修改会话目标。 */
        public final void detachVolume() {
            target = new Target();
            IMediaPlayer player = getMediaPlayer();
            if (player instanceof Controlled) ((Controlled) player).setVolumeManager(null);
        }

        /** 由播放器本身收到的 setVolume 调用。过期的回调不能操作新内核。 */
        public final void onPlayerVolume(IMediaPlayer source, float left, float right) {
            if (source != getMediaPlayer()) return;
            target.levels = new Levels(left, right, false);
            writeVolume();
        }

        @Override
        public void setVolume(float left, float right) {
            target.levels = new Levels(left, right, true);
            writeVolume();
        }

        @Override
        public void setNeedMute(boolean mute) {
            setAudioPolicy(mute, ducked);
        }

        public final void setAudioPolicy(boolean mute, boolean duck) {
            if (muted == mute && ducked == duck) return;
            muted = mute;
            ducked = duck;
            writeVolume();
        }

        public final boolean canDuck() {
            // 有自定义初始化时，只有管理器设置过的目标才能保证后续写入都经过策略。
            Levels levels = target.levels;
            return mPlayerInitSuccessListener == null || (levels != null && levels.managed);
        }

        private void writeVolume() {
            float scale = muted || outputMuted ? 0f : ducked ? 0.2f : 1f;
            Levels levels = target.levels;
            writePlayerVolume((levels == null ? 1f : levels.left) * gainLeft * scale,
                    (levels == null ? 1f : levels.right) * gainRight * scale);
            appliedLevels = levels;
        }

        protected void writePlayerVolume(float left, float right) {
            IMediaPlayer player = getMediaPlayer();
            if (player instanceof Controlled) {
                ((Controlled) player).setOutputVolume(left, right);
            } else if (player != null) {
                player.setVolume(left, right);
            }
        }
    }
}
