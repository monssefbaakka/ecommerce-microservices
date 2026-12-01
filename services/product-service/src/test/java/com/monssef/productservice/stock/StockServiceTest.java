package com.monssef.productservice.stock;

import com.monssef.productservice.common.ResourceNotFoundException;
import com.monssef.productservice.product.InsufficientStockException;
import com.monssef.productservice.product.Product;
import com.monssef.productservice.product.ProductRepository;
import com.monssef.productservice.stock.dto.ReservedItem;
import com.monssef.productservice.stock.dto.StockLine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class) // plain unit test: no Spring context, no database
class StockServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private StockReservationRepository reservationRepository;

    @InjectMocks
    private StockService service;

    private final UUID id = UUID.randomUUID();

    @Test
    void reserve_shouldRemoveStockAndReturnNameAndPrice() {
        newReservation();
        Product phone = product(1L, "iPhone 15", "999.99", 5);
        Product phoneCase = product(2L, "Case", "19.90", 50);
        when(productRepository.findAllForUpdate(Set.of(2L, 1L))).thenReturn(List.of(phone, phoneCase));

        List<ReservedItem> result = service.reserve(id, List.of(new StockLine(2L, 1), new StockLine(1L, 2)));

        assertThat(phone.getStock()).isEqualTo(3);
        assertThat(phoneCase.getStock()).isEqualTo(49);
        // same order as the request
        assertThat(result).containsExactly(
                new ReservedItem(2L, "Case", new BigDecimal("19.90"), 1),
                new ReservedItem(1L, "iPhone 15", new BigDecimal("999.99"), 2));
    }

    @Test
    void reserve_shouldSumTheLinesOfTheSameProduct() {
        newReservation();
        Product phone = product(1L, "iPhone 15", "999.99", 5);
        when(productRepository.findAllForUpdate(Set.of(1L))).thenReturn(List.of(phone));

        List<ReservedItem> result = service.reserve(id, List.of(new StockLine(1L, 2), new StockLine(1L, 3)));

        assertThat(phone.getStock()).isZero();
        assertThat(result).singleElement().extracting(ReservedItem::getQuantity).isEqualTo(5);
    }

    @Test
    void reserve_shouldThrow409_whenOneProductLacksStock() {
        newReservation();
        Product phone = product(1L, "iPhone 15", "999.99", 1);
        Product phoneCase = product(2L, "Case", "19.90", 50);
        when(productRepository.findAllForUpdate(Set.of(2L, 1L))).thenReturn(List.of(phone, phoneCase));

        // the case line passes first: the transaction rollback gives its unit back in the database
        assertThatThrownBy(() -> service.reserve(id, List.of(new StockLine(2L, 1), new StockLine(1L, 2))))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("Not enough stock for product 1 (iPhone 15): 1 left");

        assertThat(phone.getStock()).isEqualTo(1);
    }

    @Test
    void reserve_shouldThrow404_whenProductUnknown() {
        newReservation();
        when(productRepository.findAllForUpdate(Set.of(99L))).thenReturn(List.of());

        assertThatThrownBy(() -> service.reserve(id, List.of(new StockLine(99L, 1))))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Product with id 99 not found");
    }

    @Test
    void reserve_shouldAnswerTheSameWithoutTouchingTheStock_whenAskedAgain() {
        StockReservation reservation = existing(ReservationStatus.RESERVED);
        reservation.getItems().add(new ReservationItem(product(1L, "iPhone 15", "999.99", 3), 2));

        List<ReservedItem> result = service.reserve(id, List.of(new StockLine(1L, 2)));

        assertThat(result).containsExactly(new ReservedItem(1L, "iPhone 15", new BigDecimal("999.99"), 2));
        verifyNoInteractions(productRepository);
    }

    @Test
    void reserve_shouldThrow409_whenReleasedBefore() {
        existing(ReservationStatus.RELEASED);

        assertThatThrownBy(() -> service.reserve(id, List.of(new StockLine(1L, 2))))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("was released");

        verifyNoInteractions(productRepository);
    }

    @Test
    void release_shouldGiveUnitsBackAndSkipDeletedProducts() {
        StockReservation reservation = existing(ReservationStatus.RESERVED);
        Product phone = product(1L, "iPhone 15", "999.99", 3);
        reservation.getItems().add(new ReservationItem(phone, 2));
        reservation.getItems().add(new ReservationItem(product(99L, "Deleted", "1.00", 0), 1));
        when(productRepository.findAllForUpdate(Set.of(1L, 99L))).thenReturn(List.of(phone));

        service.release(id);

        assertThat(phone.getStock()).isEqualTo(5);
        assertThat(reservation.isReleased()).isTrue();
    }

    @Test
    void release_shouldDoNothing_whenAlreadyReleasedOrNeverReceived() {
        existing(ReservationStatus.RELEASED);
        service.release(id);

        UUID unknown = UUID.randomUUID();
        when(reservationRepository.insertIfAbsent(unknown, "RELEASED")).thenReturn(1);
        service.release(unknown);

        verifyNoInteractions(productRepository);
    }

    private void newReservation() {
        StockReservation reservation = existing(ReservationStatus.RESERVED);
        reservation.setItems(new ArrayList<>());
        when(reservationRepository.insertIfAbsent(id, "RESERVED")).thenReturn(1);
    }

    private StockReservation existing(ReservationStatus status) {
        StockReservation reservation = new StockReservation();
        reservation.setId(id);
        reservation.setStatus(status);
        when(reservationRepository.findForUpdateById(id)).thenReturn(Optional.of(reservation));
        return reservation;
    }

    private Product product(Long id, String name, String price, int stock) {
        Product product = new Product();
        product.setId(id);
        product.setName(name);
        product.setPrice(new BigDecimal(price));
        product.setStock(stock);
        return product;
    }
}
