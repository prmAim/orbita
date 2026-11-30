package ru.orbita.web;

import java.util.Map;
import org.springframework.web.bind.annotation.*;
import ru.orbita.account.AccountReadService;
import ru.orbita.account.api.AccountResponseMapper;
import ru.orbita.account.api.dto.*;

@RestController
@RequestMapping("/api/account")
final class AccountReadController {
  private final AccountReadService reads;
  private final AccountResponseMapper responses;

  AccountReadController(AccountReadService reads, AccountResponseMapper responses) {
    this.reads = reads;
    this.responses = responses;
  }

  @GetMapping("/assets")
  AccountPageResponse<AssetResponse> assets(@RequestParam Map<String, String> query) {
    return responses.page(
        reads.page("assets", AccountPageRequest.parse(query).toQuery()), AssetResponse.class);
  }

  @GetMapping("/orders")
  AccountPageResponse<OrderResponse> orders(@RequestParam Map<String, String> query) {
    return responses.page(
        reads.page("orders", AccountPageRequest.parse(query).toQuery()), OrderResponse.class);
  }

  @GetMapping("/operations")
  AccountPageResponse<OperationResponse> operations(@RequestParam Map<String, String> query) {
    return responses.page(
        reads.page("operations", AccountPageRequest.parse(query).toQuery()),
        OperationResponse.class);
  }

  @GetMapping("/order")
  OrderResponse order(@RequestParam String id) {
    return responses.response(reads.exact("ORDER", id), OrderResponse.class);
  }

  @GetMapping("/operation")
  OperationResponse operation(@RequestParam String id) {
    return responses.response(reads.exact("OPERATION", id), OperationResponse.class);
  }

  @GetMapping("/fill")
  FillResponse fill(@RequestParam String id) {
    return responses.response(reads.exact("FILL", id), FillResponse.class);
  }

  @GetMapping("/journal")
  ExactJournalResponse journal(@RequestParam long id) {
    return responses.response(reads.journal(id), ExactJournalResponse.class);
  }
}
