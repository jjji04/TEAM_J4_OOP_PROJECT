package com.cinema.app;

import com.cinema.member.*;
import com.cinema.movie.*;
import com.cinema.pricing.*;
import com.cinema.reservation.*;
import java.util.*;

/** Web facade: all reservations and seat occupancy belong to B's managers. */
public final class WebReservationAdapter {
    private final ReservationManager manager;
    private final ReservationService service;
    private final MovieService movies;
    public WebReservationAdapter(MemberManager members, MovieService movies) {
        this.movies = movies;
        manager = new ReservationManager(new SeatManager());
        service = new ReservationService(members, movies, manager, new PriceService());
    }
    /** 저장 기능(CinemaStorage)이 만든 예약 객체를 그대로 쓴다 → 저장·복원 대상과 같은 객체 */
    public WebReservationAdapter(MovieService movies, ReservationManager manager, ReservationService service) {
        if (movies == null || manager == null || service == null) throw new IllegalArgumentException("필요한 구성 요소가 없습니다.");
        this.movies = movies;
        this.manager = manager;
        this.service = service;
    }
    public synchronized Reservation book(Member member, Screening screening, List<String> ids, List<String> types, List<String> discounts) {
        if (screening == null || ids.size() != types.size() || ids.size() != discounts.size()) throw new IllegalArgumentException("예약 정보 오류");
        List<Ticket> tickets = new ArrayList<>();
        List<PriceService> prices = new ArrayList<>();
        for (int i=0; i<ids.size(); i++) {
            if (!List.of("adult","youth").contains(types.get(i)) || !List.of("yes","no").contains(discounts.get(i))) throw new IllegalArgumentException("티켓 정보 오류");
            tickets.add(types.get(i).equals("adult") ? new AdultTicket() : new YouthTicket());
            prices.add(new PriceService(discounts.get(i).equals("yes") ? new StudentDiscountPolicy() : new NoDiscountPolicy()));
        }
        Reservation r = service.reserve(member.getId(), screening.getScreeningId(), ids, tickets, prices);
        try { new PaymentService().pay(r.getTotalPrice()); }
        catch (RuntimeException ex) { service.completePayment(member.getId(), r.getReservationId(), false); throw ex; }
        return service.completePayment(member.getId(), r.getReservationId(), true);
    }
    public synchronized Set<String> occupied(int id) {
        Set<String> result = new HashSet<>();
        for (Seat seat : manager.getReservedSeats(movies.findScreening(id))) result.add(seat.getSeatId());
        return result;
    }
    public synchronized List<Reservation> history(Member m) { return service.getMyReservations(m.getId()); }
    public synchronized void cancel(Member m,int id) { service.cancel(m.getId(),id); }
    public synchronized boolean hasHistory(int id) { return manager.getAllReservations().stream().anyMatch(r -> r.getScreening().getScreeningId()==id); }
}
