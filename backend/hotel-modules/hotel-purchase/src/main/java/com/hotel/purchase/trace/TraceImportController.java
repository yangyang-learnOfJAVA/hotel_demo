package com.hotel.purchase.trace;

import com.hotel.common.core.domain.R;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

import static com.hotel.purchase.trace.TraceImportModels.*;

@RestController
@RequestMapping("/api/purchase/precious-trace/import")
@RequiredArgsConstructor
public class TraceImportController {
    private final TraceImportService service;

    @GetMapping("/template")
    public void template(HttpServletResponse response) { service.template(response); }

    @PostMapping(value = "/preview", consumes = "multipart/form-data")
    public R<Preview> preview(@RequestParam MultipartFile file) { return R.ok(service.preview(file)); }

    @PostMapping(value = "/confirm", consumes = "multipart/form-data")
    public R<ImportResult> confirm(@RequestParam MultipartFile file, @RequestParam String fileHash,
                                   @RequestParam(defaultValue = "false") boolean usageExcludesLosses) {
        return R.ok(service.confirm(file, fileHash, usageExcludesLosses));
    }

    @GetMapping("/batches")
    public R<List<Batch>> batches() { return R.ok(service.batches()); }

    @PostMapping("/batches/{id}/void")
    public R<Void> voidBatch(@PathVariable String id, @RequestBody VoidRequest body) {
        service.voidBatch(id, body.reason());
        return R.ok();
    }
}
