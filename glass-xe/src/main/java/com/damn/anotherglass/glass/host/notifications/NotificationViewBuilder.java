package com.damn.anotherglass.glass.host.notifications;

import android.content.Context;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.format.DateUtils;
import android.text.style.StyleSpan;

import com.damn.anotherglass.glass.host.R;
import com.damn.anotherglass.shared.BinaryData;
import com.damn.anotherglass.shared.notifications.NotificationData;
import com.google.android.glass.widget.CardBuilder;

import java.text.DateFormat;
import java.util.Date;

public class NotificationViewBuilder {

    public static CardBuilder buildView(Context context, NotificationData data) {
        BinaryData image = latestImage(data);

        // basic layout selection
        CardBuilder.Layout layout;
        if (null != image) {
            layout = CardBuilder.Layout.CAPTION;
        } else if (null != data.icon && null != data.icon.bytes) {
            layout = CardBuilder.Layout.COLUMNS;
        } else if (null != data.messages && !data.messages.isEmpty()) {
            layout = CardBuilder.Layout.COLUMNS;
        } else {
            layout = CardBuilder.Layout.TEXT;
        }

        CardBuilder builder = new CardBuilder(context, layout);

        // handle text / conversation
        StringBuilder text = new StringBuilder();
        if (null != data.conversationTitle) {
            text.append(data.conversationTitle).append("\n");
            if (null != data.title && !data.isGroupConversation) {
                // For 1-on-1, title is redundant if conversationTitle is present
            } else if (null != data.title) {
                text.append(data.title).append(": ");
            }
        } else if (null != data.title) {
            text.append(data.title).append("\n");
        }

        if (null != data.messages && !data.messages.isEmpty()) {
            for (NotificationData.Message msg : data.messages) {
                if (text.length() > 0 && text.charAt(text.length() - 1) != '\n') {
                    text.append("\n");
                }
                if (null != msg.sender && (data.isGroupConversation || !msg.sender.equals(data.title))) {
                    text.append(msg.sender).append(": ");
                }
                text.append(null != msg.text ? msg.text : null != msg.image ? context.getString(R.string.notification_photo) : "");
            }
        } else if (null != data.text) {
            if (text.length() > 0 && text.charAt(text.length() - 1) != '\n') {
                text.append("\n");
            }
            text.append(data.text);
        }
        SpannableString styled = new SpannableString(text.toString().trim());
        int titleEnd = styled.toString().indexOf('\n');
        if (titleEnd > 0)
            styled.setSpan(new StyleSpan(Typeface.BOLD), 0, titleEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        builder.setText(styled);
        builder.setFootnote(null != data.appName ? data.appName : data.packageName);

        // image (Background or Mosaic)
        int images = 0;
        if (null != image) {
            builder.addImage(BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.length));
        } else if (null != data.messages) {
            // Mosaic of senders
            for (NotificationData.Message msg : data.messages) {
                if (null != msg.senderIcon && null != msg.senderIcon.bytes) {
                    builder.addImage(BitmapFactory.decodeByteArray(msg.senderIcon.bytes, 0, msg.senderIcon.bytes.length));
                    if (++images >= 5) break; // Glass mosaic limit
                }
            }
        }

        // icon (App Icon), it would cover the faces of the senders
        if (0 == images && null != data.icon && null != data.icon.bytes) {
            builder.setIcon(BitmapFactory.decodeByteArray(data.icon.bytes, 0, data.icon.bytes.length));
        }

        // time
        CharSequence elapsed = DateUtils.formatSameDayTime(
                data.postedTime,
                new Date().getTime(),
                DateFormat.MEDIUM,
                DateFormat.SHORT);
        builder.setTimestamp(elapsed);
        return builder;
    }

    /** Picture of the notification itself, or the photo in its most recent message, if any. */
    private static BinaryData latestImage(NotificationData data) {
        if (null != data.image && null != data.image.bytes)
            return data.image;
        if (null == data.messages || data.messages.isEmpty())
            return null;
        BinaryData image = data.messages.get(data.messages.size() - 1).image;
        return null != image && null != image.bytes ? image : null;
    }

    /** Title of the detail view. */
    public static String header(NotificationData data) {
        return null != data.conversationTitle ? data.conversationTitle
                : null != data.title ? data.title
                : null != data.appName ? data.appName
                : data.packageName;
    }

}
