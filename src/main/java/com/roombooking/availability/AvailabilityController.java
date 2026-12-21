package com.roombooking.availability;

import com.roombooking.common.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Availability", description = "Common free slots for a group, and where to meet")
@RestController
@RequestMapping("/api/availability")
public class AvailabilityController {

    private final AvailabilityService service;

    public AvailabilityController(AvailabilityService service) {
        this.service = service;
    }

    @Operation(summary = "Common free slots",
            description = "Every slot within 09:00–18:00 on the date, at least `duration` minutes long and in time "
                    + "order, when all attendees are free. An attendee is busy during every non-cancelled booking "
                    + "they attend, in any room. Each slot lists the active rooms free for the whole slot and big "
                    + "enough for the group. For today, slots start from the next 15-minute step.")
    @ApiResponse(responseCode = "200", description = "Free slots in time order (empty if none)")
    @ApiResponse(responseCode = "400", description = "Missing or invalid date, duration or attendees, or a past date",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @GetMapping("/free-slots")
    public List<FreeSlotResponse> freeSlots(
            @Parameter(description = "Date (ISO yyyy-MM-dd), today or later", example = "2026-12-22")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Parameter(description = "Minimum slot length in minutes (1–540)", example = "30")
            @RequestParam @Positive @Max(540) int duration,
            @Parameter(description = "Attendee emails; repeat the parameter or comma-separate (1–50)",
                    example = "asha@example.com,ravi@example.com")
            @RequestParam @NotEmpty @Size(max = 50) List<@NotBlank @Email String> attendees) {
        return service.freeSlots(date, duration, attendees);
    }
}
