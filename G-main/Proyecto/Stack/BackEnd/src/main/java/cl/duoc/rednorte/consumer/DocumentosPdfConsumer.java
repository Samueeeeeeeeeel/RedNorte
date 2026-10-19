package cl.duoc.rednorte.consumer;

import cl.duoc.rednorte.config.RabbitMQConfig;
import cl.duoc.rednorte.farmacia.model.DispensacionReceta;
import cl.duoc.rednorte.producer.dto.RecetaMedicaEventDTO;
import cl.duoc.rednorte.service.PdfGeneratorService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

import java.io.IOException;

@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentosPdfConsumer {

    private final PdfGeneratorService pdfGeneratorService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @RabbitListener(queues = RabbitMQConfig.QUEUE_DOCS_PDF, containerFactory = "rabbitListenerContainerFactory")
    public void procesarGeneracionPdfReceta(RecetaMedicaEventDTO payload, Channel channel, Message message) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();

        try {
            log.info("📄 [GENERADOR PDF] Generando documento digital de Receta & Epicrisis para: {}", 
                     payload.nombrePaciente());
            
            String farmacosJson = "[]";
            if (payload.medicamentos() != null) {
                farmacosJson = objectMapper.writeValueAsString(payload.medicamentos());
            }

            DispensacionReceta dummy = DispensacionReceta.builder()
                    .idDispensacion(payload.idListaEspera() != null ? payload.idListaEspera() : 100L)
                    .idListaEspera(payload.idListaEspera())
                    .rutPaciente(payload.rutPaciente())
                    .nombrePaciente(payload.nombrePaciente())
                    .medicoTratante(payload.medicoTratante())
                    .diagnostico(payload.diagnosticoCIE10())
                    .farmacosDetalle(farmacosJson)
                    .indicaciones(payload.indicaciones())
                    .fechaEmision(payload.fechaAlta())
                    .build();

            byte[] pdfBytes = pdfGeneratorService.generarRecetaEpicrisisPdf(dummy);
            log.info("📄 [GENERADOR PDF] Documento PDF compilado con éxito ({} bytes).", pdfBytes.length);

            channel.basicAck(deliveryTag, false);
            log.info("✅ [GENERADOR PDF] Documento almacenado y confirmado (ACK).");

        } catch (Exception e) {
            log.error("❌ [GENERADOR PDF] Error al compilar documento PDF: {}", e.getMessage());
            channel.basicNack(deliveryTag, false, false);
        }
    }
}
