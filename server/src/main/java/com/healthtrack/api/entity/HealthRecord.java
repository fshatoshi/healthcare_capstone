package com.healthtrack.api.entity;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.DBRef;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

/**
 * Mesure de sante. Les bornes (Bean Validation) ne s'appliquent que lorsque le
 * champ est fourni : un enregistrement VITALS n'a pas forcement de "steps".
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "health_records")
public class HealthRecord {

    @Id
    private String id;

    @DBRef
    private User user;

    @NotNull
    private RecordType type;

    private String value;

    @Min(20) @Max(300)
    private Integer heartRate;

    @Pattern(regexp = "\\d{2,3}/\\d{2,3}", message = "doit etre au format sys/dia, ex. 120/80")
    private String bloodPressure;

    @DecimalMin("20") @DecimalMax("600")
    private Double bloodGlucose;

    @Min(0) @Max(100000)
    private Integer steps;

    @Min(0) @Max(1440)
    private Integer activeMinutes;

    @DecimalMin("0") @DecimalMax("24")
    private Double sleepDuration;

    @Min(1) @Max(5)
    private Integer sleepQuality;

    @CreatedDate
    private LocalDateTime timestamp;

    private String source;

    public enum RecordType {
        VITALS, ACTIVITY, SLEEP, EHR
    }
}
