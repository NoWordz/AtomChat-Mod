package com.atom.chat.render;

import org.joml.Matrix3x2fc;
import org.joml.Matrix4f;

/** Converts vanilla's affine GUI pose to the matrix used by the existing painters. */
public final class GuiPose {
    private GuiPose() {}

    public static Matrix4f asMatrix4(Matrix3x2fc pose) {
        return new Matrix4f().m00(pose.m00()).m01(pose.m01())
                .m10(pose.m10()).m11(pose.m11()).m30(pose.m20()).m31(pose.m21());
    }
}
