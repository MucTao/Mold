package org.muc.ui.design

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 界面组件的圆角半径。
 *
 * 作为圆角半径的统一来源：
 * - 在 Material 主题中 ([MoldTheme])；
 * - 在 `core/ui` 的通用组件中。
 *
 * @param value 圆角半径（dp）。
 * @param shape 圆角形状。
 */
@Immutable
data class MoldCornerRadius(
    val value: Dp = 10.dp,
    val shape: CornerBasedShape = RoundedCornerShape(value),
) {
    companion object {
        /** 无圆角。 */
        val NONE = MoldCornerRadius(0.dp, RoundedCornerShape(0.dp))
        val XSMALL = MoldCornerRadius(4.dp, RoundedCornerShape(4.dp))
        /** 小圆角。 */
        val SMALL = MoldCornerRadius(6.dp, RoundedCornerShape(6.dp))
        /** 默认基础圆角。 */
        val MEDIUM = MoldCornerRadius()
        /** 明显圆角。 */
        val LARGE = MoldCornerRadius(14.dp, RoundedCornerShape(14.dp))
        /** 强圆角。 */
        val XLARGE = MoldCornerRadius(18.dp, RoundedCornerShape(18.dp))
        /** 圆形（完全圆角）。 */
        val CIRCLE = MoldCornerRadius(666.dp, CircleShape)
    }
}
