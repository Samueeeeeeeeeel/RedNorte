package cl.duoc.rednorte.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO de respuesta con métricas, offsets y configuración vigente de un Stream en RabbitMQ.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StreamDetailResponseDTO {
    private String name;
    private String type;
    private boolean exists;
    private long firstOffset;
    private long committedChunkId;
    private int messageCount;
    private int consumerCount;
    private Long maxLengthBytes;
    private Long maxAgeSeconds;
    private String status;
    private String policyApplied;
}
