package com.damn.glass.shared.notifications;

import androidx.annotation.NonNull;

import com.damn.anotherglass.shared.notifications.NotificationData;

import java.io.Serializable;
import java.util.Objects;

public class NotificationId implements Serializable {
    public final String packageName;
    public final int id;
    // apps can reuse an id with different tags, only the key tells such notifications apart
    public final String key;

    public NotificationId(NotificationData data) {
        packageName = data.packageName;
        id = data.id;
        key = data.key;
    }

    @Override
    public int hashCode() {
        return Objects.hash(packageName, id, key);
    }

    @NonNull
    @Override
    public String toString() {
        return "NotificationId{" +
                "packageName='" + packageName + '\'' +
                ", id=" + id +
                ", key='" + key + '\'' +
                '}';
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof NotificationId)) return false;
        //noinspection PatternVariableCanBeUsed Java 1.8 target
        NotificationId that = (NotificationId) o;
        return id == that.id &&
                Objects.equals(packageName, that.packageName) &&
                Objects.equals(key, that.key);
    }
}
