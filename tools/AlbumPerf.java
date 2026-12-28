package studio.rollport;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Host JVM comparison of the same album operations in two builds.
 * Compile this source against the debug Kotlin classes and kotlin-stdlib.
 * No Android device, storage I/O, real filenames or network delays are involved.
 */
public final class AlbumPerf {
    private static final DateTimeFormatter FORMAT =
            DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss", Locale.ROOT);
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 25, 20, 0);
    private static final byte[][] SIGNATURES = new byte[3][192];
    private static volatile Object published;
    private static long checksum;

    static {
        Arrays.fill(SIGNATURES[1], (byte) 85);
        Arrays.fill(SIGNATURES[2], (byte) 170);
    }

    private static List<Photo> pictures(int count, int perDay) {
        List<Photo> photos = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String date = START.minusDays(i / perDay).minusSeconds(i % perDay * 10L).format(FORMAT);
            photos.add(new Photo(count - i, "D_" + (count - i) + ".JPG", 130000,
                    4500, 3000, date, false, 1, 65));
        }
        return photos;
    }

    private static long[] browse(List<Photo> input) {
        long snapshots = 0;
        long seen = 0;
        List<Shot> view = Collections.emptyList();
        long begin = System.nanoTime();
        ShotIndex index = new ShotIndex();
        for (Photo photo : input) {
            index.add(photo);
            long start = System.nanoTime();
            view = index.snapshot();
            published = view;
            snapshots += System.nanoTime() - start;
            seen += view.get(view.size() - 1).getId();
        }
        long catalogue = System.nanoTime() - begin; // includes snapshots, do not add them twice

        YearMonth month = YearMonth.of(2026, 12);
        long start = System.nanoTime();
        PreviewPlan plan = new PreviewPlan(view);
        int count = 0;
        for (Shot shot = plan.next(month); shot != null; shot = plan.next(month)) {
            seen += shot.getId() * ++count;
            if (plan.getLookingForCover()) plan.offer(shot, SIGNATURES[(int) (shot.getId() % 3)]);
        }
        if (count != view.size()) throw new AssertionError("Not all captures scheduled");
        long calendar = System.nanoTime() - start;

        List<Long> ids = new ArrayList<>();
        for (Shot shot : view) ids.add(shot.getId());
        start = System.nanoTime();
        PhotoRange range = new PhotoRange(ids, 60L, Collections.emptySet());
        for (int step = 0; step < 480; step++) {
            int delta = Math.min(step % 60, 59 - step % 60);
            Set<Long> selected = range.through(60 - delta);
            if (selected.size() != delta + 1) throw new AssertionError("Incorrect selection");
            published = selected;
            seen += selected.size();
        }
        long drag = System.nanoTime() - start;
        checksum = seen;
        return new long[] {catalogue, snapshots, calendar, drag};
    }

    /** All RAWs arrive after the JPEGs. Exercise the equality check made by StateFlow too. */
    private static long[] pair(List<Photo> photos) {
        int count = photos.size() / 2;
        ShotIndex index = new ShotIndex();
        for (int i = 0; i < count; i++) index.add(photos.get(i));
        List<Shot> previous = index.snapshot();
        long begin = System.nanoTime();
        for (int i = 0; i < count; i++) {
            index.add(photos.get(i + count));
            List<Shot> next = index.snapshot();
            if (previous.equals(next) || previous.get(i).getPaired() || !next.get(i).getPaired()) {
                throw new AssertionError("Pair not published immutably");
            }
            published = next;
            previous = next;
        }
        long elapsed = System.nanoTime() - begin;
        checksum = previous.stream().filter(Shot::getPaired).count();
        if (checksum != count) throw new AssertionError("Missing RAWs");
        return new long[] {elapsed};
    }

    public static void main(String[] args) {
        if (args.length != 2) throw new IllegalArgumentException("Usage: AlbumPerf count photos-per-day|pairs");
        int n = Integer.parseInt(args[0]);
        boolean delayed = "pairs".equals(args[1]);
        int perDay = delayed ? 12 : Integer.parseInt(args[1]);
        if (n < 60 || perDay < 1) throw new IllegalArgumentException("Use at least 60 captures");
        List<Photo> photos = pictures(n, perDay);
        if (delayed) {
            for (int i = 0; i < n; i++) {
                Photo jpeg = photos.get(i);
                photos.add(new Photo(jpeg.getId() + n, jpeg.getName().replace(".JPG", ".NEF"),
                        20000000, 4500, 3000, jpeg.getTaken(), true, 1, 65));
            }
        }
        String[] names = delayed ? new String[] {"pairs"} :
                new String[] {"catalogue", "snapshots", "calendar", "sweep"};
        long[][] results = new long[names.length][9];
        for (int sample = -4; sample < 9; sample++) {
            long[] t = delayed ? pair(photos) : browse(photos);
            if (sample >= 0) {
                for (int j = 0; j < t.length; j++) results[j][sample] = t[j];
            }
        }
        System.out.printf("n=%d perDay=%s checksum=%d%n", n, args[1], checksum);
        for (int j = 0; j < names.length; j++) {
            long[] column = results[j];
            Arrays.sort(column);
            System.out.printf(Locale.ROOT, "%s median-ms %.4f min %.4f max %.4f%n", names[j],
                    column[4] / 1e6, column[0] / 1e6, column[8] / 1e6);
        }
    }
}
