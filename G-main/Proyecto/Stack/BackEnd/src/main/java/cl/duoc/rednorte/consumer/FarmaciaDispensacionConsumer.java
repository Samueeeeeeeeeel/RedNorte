package cl.duoc.rednorte.consumer;

import cl.duoc.rednorte.config.RabbitMQConfig;
import cl.duoc.rednorte.farmacia.model.DispensacionReceta;
import cl.duoc.rednorte.farmacia.repository.DispensacionRecetaRepository;
import cl.duoc.rednorte.producer.dto.RecetaMedicaEventDTO;
import cl.duoc.rednorte.service.FirebaseEventPublisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class FarmaciaDispensacionConsumer {

    private final DispensacionRecetaRepository dispensacionRepository;
    private final FirebaseEventPublisher firebaseEventPublisher;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @RabbitListener(queues = RabbitMQConfig.QUEUE_FARMACIA_DISP, containerFactory = "rabbitListenerContainerFactory")
    public void procesarOrdenFarmacia(RecetaMedicaEventDTO payload, Channel channel, Message message) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();

        try {
            log.info("🏥 [FARMACIA DISPENSACIÓN] Nueva orden recibida para paciente: {} (RUT: {})", 
                     payload.nombrePaciente(), payload.rutPaciente());
            log.info("📋 [FARMACIA DISPENSACIÓN] Médico: {} | Fármacos a preparar: {}", 
                     payload.medicoTratante(), payload.medicamentos());

            String farmacosJson = "[]";
            if (payload.medicamentos() != null) {
                farmacosJson = objectMapper.writeValueAsString(payload.medicamentos());
            }

            DispensacionReceta orden = DispensacionReceta.builder()
                    .idListaEspera(payload.idListaEspera())
                    .rutPaciente(payload.rutPaciente())
                    .nombrePaciente(payload.nombrePaciente())
                    .emailPaciente(payload.emailPaciente())
                    .medicoTratante(payload.medicoTratante())
                    .diagnostico(payload.diagnosticoCIE10())
                    .farmacosDetalle(farmacosJson)
                    .indicaciones(payload.indicaciones())
                    .estado("PENDIENTE")
                    .fechaEmision(payload.fechaAlta() != null ? payload.fechaAlta() : LocalDateTime.now())
                    .build();

            dispensacionRepository.save(orden);

            // Confirmar procesamiento exitoso en farmacia
            channel.basicAck(deliveryTag, false);
            log.info("✅ [FARMACIA DISPENSACIÓN] Picking de medicamentos registrado en DB y confirmado (ACK) para: {}", payload.rutPaciente());

            // Notificar a Firebase para actualización en tiempo real en frontend
            try {
                firebaseEventPublisher.publishTriageUpdate();
            } catch (Exception ex) {
                log.warn("Aviso: No se pudo emitir evento Firebase para farmacia: {}", ex.getMessage());
            }

        } catch (Exception e) {
            log.error("❌ [FARMACIA DISPENSACIÓN] Error al procesar receta: {}", e.getMessage());
            channel.basicNack(deliveryTag, false, false);
        }
    }
}
