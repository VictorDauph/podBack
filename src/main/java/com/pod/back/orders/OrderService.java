package com.pod.back.orders;

import com.pod.back.entities.Address;
import com.pod.back.entities.Order;
import com.pod.back.entities.OrderItem;
import com.pod.back.entities.Product;
import com.pod.back.entities.ProductVariant;
import com.pod.back.entities.User;
import com.pod.back.enums.OrderStatus;
import com.pod.back.exceptions.ResourceNotFoundException;
import com.pod.back.orders.dto.CreateOrderRequest;
import com.pod.back.orders.dto.OrderResponse;
import com.pod.back.orders.dto.ShippingQuoteResponse;
import com.pod.back.printful.PrintfulService;
import com.pod.back.printful.dto.PrintfulOrderResponse;
import com.pod.back.printful.dto.RecipientDto;
import com.pod.back.repositories.OrderRepository;
import com.pod.back.repositories.ProductVariantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductVariantRepository productVariantRepository;
    private final PrintfulService printfulService;
    private final ShippingService shippingService;

    public OrderService(OrderRepository orderRepository, ProductVariantRepository productVariantRepository,
                         PrintfulService printfulService, ShippingService shippingService) {
        this.orderRepository = orderRepository;
        this.productVariantRepository = productVariantRepository;
        this.printfulService = printfulService;
        this.shippingService = shippingService;
    }

    // Lecture seule : rien n'est enregistré, ni chez nous ni chez Printful.
    public ShippingQuoteResponse quote(CreateOrderRequest request) {
        return ShippingQuoteResponse.from(
                shippingService.quote(resolveLines(request), request.shippingAddress().toEntity()));
    }

    // Le port est recalculé ici côté serveur (jamais repris d'un montant envoyé par le front) :
    // il peut différer légèrement du devis si les prix ou tarifs Printful ont bougé entre-temps.
    @Transactional
    public OrderResponse create(User user, CreateOrderRequest request) {
        List<ShippingService.Line> lines = resolveLines(request);
        Address address = request.shippingAddress().toEntity();
        ShippingService.Quote quote = shippingService.quote(lines, address);

        List<OrderItem> items = lines.stream()
                .map(line -> OrderItem.builder()
                        .productVariant(line.variant())
                        .quantity(line.quantity())
                        .price(line.variant().getPrice())
                        .build())
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));

        Order order = Order.builder()
                .user(user)
                .items(items)
                .totalAmount(quote.total())
                .shippingCost(quote.customerShippingCost())
                .realShippingCost(quote.realShippingCost())
                .shippingMethod(quote.shippingMethod())
                .orderStatus(OrderStatus.PENDING)
                .shippingAddress(address)
                .build();
        items.forEach(item -> item.setOrder(order));

        return OrderResponse.from(orderRepository.save(order));
    }

    private List<ShippingService.Line> resolveLines(CreateOrderRequest request) {
        return request.items().stream()
                .map(itemRequest -> {
                    ProductVariant variant = productVariantRepository.findById(itemRequest.productVariantId())
                            .orElseThrow(() -> new ResourceNotFoundException(
                                    "Variante introuvable (id=" + itemRequest.productVariantId() + ")"));
                    Product product = variant.getProduct();
                    if (!product.isAvailable() || !product.isReady()) {
                        throw new IllegalArgumentException("Produit indisponible : " + product.getName());
                    }
                    return new ShippingService.Line(variant, itemRequest.quantity());
                })
                .toList();
    }

    public List<OrderResponse> listOwn(User user) {
        return orderRepository.findByUser(user).stream()
                .map(OrderResponse::from)
                .toList();
    }

    public List<OrderResponse> listAll() {
        return orderRepository.findAll().stream()
                .map(OrderResponse::from)
                .toList();
    }

    public OrderResponse getOwnOrAdmin(User user, Long orderId) {
        Order order = findOrThrow(orderId);
        requireOwnerOrAdmin(user, order);
        return OrderResponse.from(order);
    }

    @Transactional
    public OrderResponse cancel(User user, Long orderId) {
        Order order = findOrThrow(orderId);
        requireOwnerOrAdmin(user, order);
        if (order.getOrderStatus() != OrderStatus.PENDING) {
            throw new IllegalStateException(
                    "Seule une commande PENDING peut être annulée (statut actuel : " + order.getOrderStatus() + ")");
        }
        order.setOrderStatus(OrderStatus.CANCELLED);
        return OrderResponse.from(orderRepository.save(order));
    }

    // Déclenché par une action admin faute d'intégration de paiement pour l'instant : marque la
    // commande payée et la pousse aussitôt chez Printful en brouillon (confirm=false). Une seule
    // transaction : si l'appel Printful échoue, le passage à PAID est annulé avec le reste
    // (rollback), la commande redevient PENDING et l'admin peut retenter /pay.
    @Transactional
    public OrderResponse markPaidAndPushToPrintful(Long orderId) {
        Order order = findOrThrow(orderId);
        if (order.getOrderStatus() != OrderStatus.PENDING) {
            throw new IllegalStateException(
                    "Seule une commande PENDING peut être marquée payée (statut actuel : " + order.getOrderStatus() + ")");
        }

        List<Long> missingMapping = order.getItems().stream()
                .filter(item -> item.getProductVariant().getPrintfulSyncVariantId() == null)
                .map(item -> item.getProductVariant().getId())
                .toList();
        if (!missingMapping.isEmpty()) {
            throw new IllegalStateException(
                    "Variantes sans mapping Printful (printfulSyncVariantId manquant) : " + missingMapping);
        }

        order.setOrderStatus(OrderStatus.PAID);

        RecipientDto recipient = buildRecipient(order);
        List<com.pod.back.printful.dto.OrderItemRequest> printfulItems = order.getItems().stream()
                .map(item -> new com.pod.back.printful.dto.OrderItemRequest(
                        item.getProductVariant().getPrintfulSyncVariantId(), item.getQuantity(), null))
                .toList();

        var printfulRequest = new com.pod.back.printful.dto.CreateOrderRequest(
                recipient, printfulItems, String.valueOf(order.getId()), false, order.getShippingMethod());

        PrintfulOrderResponse printfulResponse = printfulService.createOrder(printfulRequest);
        order.setPrintfulOrderId(printfulResponse.id());

        return OrderResponse.from(orderRepository.save(order));
    }

    private RecipientDto buildRecipient(Order order) {
        Address address = order.getShippingAddress();
        User user = order.getUser();
        String fullName = ((user.getFirstName() == null ? "" : user.getFirstName()) + " "
                + (user.getLastName() == null ? "" : user.getLastName())).trim();
        return new RecipientDto(
                fullName.isBlank() ? user.getEmail() : fullName,
                address.getStreet(),
                address.getComplement(),
                address.getCity(),
                null,
                address.getCountryCode(),
                address.getZipCode(),
                null,
                user.getEmail()
        );
    }

    private Order findOrThrow(Long orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Commande introuvable (id=" + orderId + ")"));
    }

    // 404 (pas 403) pour un appelant qui n'est ni propriétaire ni admin : ne révèle pas
    // l'existence de la commande d'un autre utilisateur, même convention que le secret du
    // webhook Printful.
    private void requireOwnerOrAdmin(User user, Order order) {
        boolean isOwner = order.getUser().getId().equals(user.getId());
        boolean isAdmin = user.getRole() == com.pod.back.enums.Role.ADMIN;
        if (!isOwner && !isAdmin) {
            throw new ResourceNotFoundException("Commande introuvable (id=" + order.getId() + ")");
        }
    }
}
