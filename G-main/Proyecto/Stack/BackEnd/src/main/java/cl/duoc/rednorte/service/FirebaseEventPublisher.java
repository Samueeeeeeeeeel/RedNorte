package cl.duoc.rednorte.service;

import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.HashMap;
import java.util.Map;

@Service
public class FirebaseEventPublisher {

    public void publishTriageUpdate() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    doPublish();
                }
            });
        } else {
            doPublish();
        }
    }

    private void doPublish() {
        try {
            DatabaseReference ref = FirebaseDatabase.getInstance().getReference("notificaciones/triage");
            Map<String, Object> update = new HashMap<>();
            update.put("lastUpdate", System.currentTimeMillis());
            
            ref.setValueAsync(update);
            System.out.println("Firebase RTDB: Notificación de actualización de triage enviada.");
        } catch (Exception e) {
            System.err.println("Error publicando evento en Firebase: " + e.getMessage());
        }
    }
}
