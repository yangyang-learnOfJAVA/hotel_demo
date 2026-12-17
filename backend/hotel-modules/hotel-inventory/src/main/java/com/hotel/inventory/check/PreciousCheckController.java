package com.hotel.inventory.check;

import com.hotel.common.core.domain.R;
import com.hotel.common.core.page.PageResult;
import com.hotel.inventory.check.domain.CheckCreateRequest;
import com.hotel.inventory.check.domain.CheckQuery;
import com.hotel.inventory.check.domain.InvCheck;
import com.hotel.inventory.check.domain.InvCheckLine;
import com.hotel.inventory.check.service.CheckService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 贵重品盘点 vs 账面差额。非贵重品不要走本包。
 */
@RestController
@RequestMapping("/api/inventory/checks")
@RequiredArgsConstructor
public class PreciousCheckController {

    private final CheckService checkService;

    @GetMapping
    public R<PageResult<InvCheck>> page(CheckQuery query) {
        return R.ok(checkService.page(query));
    }

    @GetMapping("/diffs")
    public R<List<InvCheckLine>> diffs(@RequestParam(required = false) Long checkId) {
        return R.ok(checkService.listDiff(checkId));
    }

    @GetMapping("/{id}")
    public R<InvCheck> detail(@PathVariable Long id) {
        return R.ok(checkService.detail(id));
    }

    @PostMapping
    public R<InvCheck> create(@Valid @RequestBody CheckCreateRequest request) {
        return R.ok(checkService.create(request));
    }
}
