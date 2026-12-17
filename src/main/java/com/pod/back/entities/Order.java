package com.pod.back.entities;

import com.pod.back.enums.OrderStatus;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "orders")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<OrderItem> items = new ArrayList<>();

    // Sous-total articles + frais de port facturés au client (shippingCost).
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal totalAmount;

    // Frais de port facturés au client (0 si livraison offerte) -- voir ShippingService.
    // Colonnes nullables : les commandes antérieures au calcul de port n'en ont pas.
    @Column(name = "shipping_cost", precision = 10, scale = 2)
    private BigDecimal shippingCost;

    // Tarif Printful estimé au moment de la commande (coût réel pour nous, non exposé au client).
    @Column(name = "real_shipping_cost", precision = 10, scale = 2)
    private BigDecimal realShippingCost;

    // Méthode Printful retenue au devis (ex: "STANDARD"), transmise à la création chez Printful.
    @Column(name = "shipping_method")
    private String shippingMethod;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private OrderStatus orderStatus= OrderStatus.PENDING;

    // Adresse de livraison simplifiée
    @Embedded
    private Address shippingAddress;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    // Id de la commande côté Printful une fois poussée (après passage en PAID). Null jusqu'à
    // l'appel PrintfulService.createOrder réussi.
    @Column(name = "printful_order_id")
    private Long printfulOrderId;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }


}