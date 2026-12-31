package id.hozinking.ytplayer;

import java.util.Objects;

/**
 * Satu item Daftar Saya/Riwayat: judul, URL, dan waktu ditambahkan.
 * Murni tanpa Android supaya format simpan bisa dites di JVM.
 */
final class LibraryItem {
    final String title;
    final String url;
    final long addedAt;

    LibraryItem(String title, String url, long addedAt) {
        this.title = title == null ? "" : title;
        this.url = url == null ? "" : url;
        this.addedAt = addedAt;
    }

    LibraryItem withTitle(String newTitle) {
        return new LibraryItem(newTitle, url, addedAt);
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof LibraryItem)) return false;
        LibraryItem other = (LibraryItem) o;
        return title.equals(other.title) && url.equals(other.url)
                && addedAt == other.addedAt;
    }

    @Override public int hashCode() {
        return Objects.hash(title, url, addedAt);
    }

    @Override public String toString() {
        return title + " <" + url + ">";
    }
}
