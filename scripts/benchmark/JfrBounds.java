package benchmark;

import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import jdk.jfr.EventType;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordingFile;

/** 用录制中的事件类型、有效设置和时间边界区分真实零次与缺少观测。 */
final class JfrBounds {
    private static final Set<String> EVENTS = Set.of("jdk.GCPhasePause", "jdk.VirtualThreadPinned", "jdk.ZAllocationStall");

    static void main(String[] args) throws Exception {
        try (var recording = new RecordingFile(Path.of(args[0]))) {
            Set<Long> ids = new HashSet<>();
            for (EventType type : recording.readEventTypes()) {
                if (EVENTS.contains(type.getName())) {
                    ids.add(type.getId());
                    System.out.println("type\t" + type.getId() + "\t" + type.getName());
                }
            }
            Instant first = null, last = null;
            while (recording.hasMoreEvents()) {
                RecordedEvent event = recording.readEvent();
                if (event.getEventType().getName().equals("jdk.ActiveSetting") && ids.contains(event.getLong("id"))) {
                    System.out.println("setting\t" + event.getLong("id") + "\t" + event.getStartTime()
                            + "\t" + event.getString("name") + "\t" + event.getString("value"));
                }
                Instant start = event.getStartTime();
                Instant end = event.getEndTime();
                if (first == null || start.isBefore(first))
                    first = start;
                if (last == null || end.isAfter(last))
                    last = end;
            }
            if (first != null)
                System.out.println("bounds\t" + first + "\t" + last);
        }
    }
}
