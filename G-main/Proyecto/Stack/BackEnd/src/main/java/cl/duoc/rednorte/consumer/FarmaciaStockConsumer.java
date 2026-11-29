package cl.duoc.rednorte.consumer;

import cl.duoc.rednorte.config.RabbitMQConfig;
import cl.duoc.rednorte.farmacia.model.InventarioFarmacia;
import cl.duoc.rednorte.farmacia.repository.InventarioFarmaciaRepository;
import cl.duoc.rednorte.producer.dto.RecetaMedicaEventDTO;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class FarmaciaStockConsumer {

    private final InventarioFarmaciaRepository inventarioRepository;

    @RabbitListener(queues = RabbitMQConfig.QUEUE_FARMACIA_STOCK, containerFactory = "rabbitListenerContainerFactory")
    @Transactional
    public void procesarDescuentoInventario(RecetaMedicaEventDTO payload, Channel channel, Message message) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();

        try {
            if (payload.medicamentos() != null && !payload.medicamentos().isEmpty()) {
                for (var med : payload.medicamentos()) {
                    String principio = med.principioActivo() != null ? med.principioActivo().trim() : "";
                    
                    List<InventarioFarmacia> items = inventarioRepository.findByPrincipioActivoContainingIgnoreCase(principio);
                    if (!items.isEmpty()) {
                        InventarioFarmacia inv = items.get(0);
                        log.info("📦 [CONTROL DE STOCK] Fármaco '{}' verificado en bodega. Stock actual disponible: {} un. (Pendiente de picking/despacho)", 
                                 inv.getPrincipioActivo(), inv.getStockActual());
                    } else {
                        log.warn("⚠️ [CONTROL DE STOCK] Medicamento [{}] no encontrado en catálogo de inventario.", principio);
                    }
                }
            }

            channel.basicAck(deliveryTag, false);
            log.info("✅ [CONTROL DE STOCK] Verificación de inventario para picking registrada (ACK).");

        } catch (Exception e) {
            log.error("❌ [CONTROL DE STOCK] Error al verificar inventario: {}", e.getMessage());
            channel.basicNack(deliveryTag, false, false);
        }
    }
}
