package cl.duoc.rednorte.admin.service;

import cl.duoc.rednorte.admin.dto.CreateStreamRequestDTO;
import cl.duoc.rednorte.admin.dto.StreamDetailResponseDTO;
import cl.duoc.rednorte.admin.dto.UpdateStreamConfigRequestDTO;

import java.util.List;
import java.util.Map;

/**
 * Interfaz de servicio para administrar Streams (equivalente funcional a tópicos/particiones)
 * en el clúster RabbitMQ Streams.
 */
public interface StreamAdminService {

    List<Map<String, Object>> listStreams();

    StreamDetailResponseDTO createStream(CreateStreamRequestDTO request);

    StreamDetailResponseDTO getStreamDetails(String streamName);

    StreamDetailResponseDTO updateStreamConfig(String streamName, UpdateStreamConfigRequestDTO request);

    boolean deleteStream(String streamName);
}
