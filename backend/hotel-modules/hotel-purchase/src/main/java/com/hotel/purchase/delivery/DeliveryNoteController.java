package com.hotel.purchase.delivery;

import com.hotel.common.core.domain.R;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 送货单识别、人工校对、匹配申报与实收回填。
 */
@RestController
@RequestMapping("/api/purchase/deliveries")
@RequiredArgsConstructor
public class DeliveryNoteController {

    private final DeliveryService deliveryService;

    @GetMapping("/ping")
    public R<String> ping() {
        return R.ok("hotel-purchase:delivery");
    }

    @GetMapping("/board")
    public R<DeliveryBoard> board() {
        return R.ok(deliveryService.board());
    }

    @GetMapping("/candidates")
    public R<List<DeliveryMatchInfo>> candidates(@RequestParam(required = false) String keyword,
                                                 @RequestParam(required = false) String date) {
        return R.ok(deliveryService.candidates(keyword, date));
    }

    @PostMapping(value = "/recognize", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<DeliveryBoard> recognize(@RequestPart("file") MultipartFile file) {
        return R.ok(deliveryService.upload(file));
    }

    @PostMapping("/blank")
    public R<DeliveryBoard> createBlank() {
        return R.ok(deliveryService.createBlank());
    }

    @PutMapping("/{id}")
    public R<DeliveryBoard> saveDraft(@PathVariable("id") Long id, @RequestBody DeliverySaveRequest request) {
        return R.ok(deliveryService.saveDraft(id, request));
    }

    @PostMapping("/{id}/confirm")
    public R<DeliveryBoard> confirm(@PathVariable("id") Long id) {
        return R.ok(deliveryService.confirm(id));
    }

    @DeleteMapping("/{id}")
    public R<DeliveryBoard> deleteDraft(@PathVariable("id") Long id) {
        deliveryService.deleteDraft(id);
        return R.ok(deliveryService.board());
    }

    @DeleteMapping(value = "/{id}", params = "compact=true")
    public R<Long> deleteDraftCompact(@PathVariable("id") Long id) {
        deliveryService.deleteDraft(id);
        return R.ok(id);
    }
}
