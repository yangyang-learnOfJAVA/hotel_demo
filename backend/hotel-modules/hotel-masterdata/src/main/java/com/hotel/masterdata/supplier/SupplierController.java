package com.hotel.masterdata.supplier;

import com.hotel.common.core.domain.R;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/master/suppliers")
public class SupplierController {

    @GetMapping("/ping")
    public R<String> ping() {
        return R.ok("hotel-masterdata:supplier");
    }
}
