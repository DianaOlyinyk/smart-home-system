package server.scheduling;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import server.devices.AccessRole;
import server.devices.Device;
import server.devices.DeviceRepository;

import java.util.List;

@Component
public class OrphanDeviceReportTask {

    private static final Logger log = LoggerFactory.getLogger(OrphanDeviceReportTask.class);

    private final DeviceRepository deviceRepository;

    public OrphanDeviceReportTask(DeviceRepository deviceRepository) {
        this.deviceRepository = deviceRepository;
    }

    @Scheduled(cron = "${smarthome.scheduling.orphan-report.cron:0 0 * * * *}", zone = "Europe/Kyiv")
    @SchedulerLock(name = "OrphanDeviceReport", lockAtLeastFor = "PT1M", lockAtMostFor = "PT10M")
    @Transactional(readOnly = true)
    public void reportDevicesWithoutOwner() {
        List<String> names = deviceRepository.findAllWithAccesses().stream()
                .filter(device -> device.getAccesses().stream()
                        .noneMatch(access -> access.getRole() == AccessRole.OWNER))
                .map(Device::getName)
                .toList();
        if (!names.isEmpty()) {
            log.warn("Пристрої без власника ({}): {}", names.size(), names);
        }
    }
}
