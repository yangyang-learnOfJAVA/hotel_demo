package com.hotel.purchase.requisition;

import com.hotel.common.core.domain.R;
import lombok.RequiredArgsConstructor;
import com.hotel.common.exception.BizException;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 厨房食材申报。按部门提交，管理端集中通过或退回；贵重食材可报损。
 * 送货实收、分给厨房和日成本仍走各自接口。
 */
@RestController
@RequestMapping("/api/purchase/requisitions")
@RequiredArgsConstructor
public class RequisitionController {

    private final KitchenRequisitionService kitchenRequisitionService;

    private static final HttpClient SPEECH = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(2)).build();

    @PostMapping(value = "/speech", consumes = "application/octet-stream")
    public R<String> recognize(HttpServletRequest request) {
        kitchenRequisitionService.requireKitchenEmployee();
        try {
            byte[] pcm = request.getInputStream().readNBytes(960001);
            if (pcm.length < 3200 || pcm.length > 960000 || pcm.length % 2 != 0) {
                throw new BizException("请录制 0.1 至 30 秒的语音");
            }
            HttpRequest query = HttpRequest.newBuilder(URI.create("http://127.0.0.1:18090/recognize"))
                    .timeout(Duration.ofSeconds(25)).header("Content-Type", "application/octet-stream")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(pcm)).build();
            HttpResponse<String> response = SPEECH.send(query, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new BizException("本地语音识别失败，请重新录音");
            return R.ok(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException("语音识别已中断");
        } catch (IOException e) {
            throw new BizException("本地语音服务暂不可用，请稍后重试或手动输入");
        }
    }

    @GetMapping("/ping")
    public R<String> ping() {
        return R.ok("hotel-purchase:requisition");
    }

    @GetMapping("/board")
    public R<KitchenBoard> board(@RequestParam(required = false) String knownUpdatedAt) {
        return R.ok(kitchenRequisitionService.board(knownUpdatedAt));
    }

    @GetMapping("/catalog")
    public R<CatalogPage> catalog(@RequestParam(required = false) String department,
                                  @RequestParam(required = false) String category,
                                  @RequestParam(required = false) String q,
                                  @RequestParam(required = false) Integer offset,
                                  @RequestParam(required = false) Integer limit) {
        return R.ok(kitchenRequisitionService.catalog(department, category, q, offset, limit));
    }

    @PostMapping("/submit")
    public R<KitchenBoard> submit(@RequestBody SubmitRequest request,
                                  @RequestParam(defaultValue = "true") boolean includeBoard) {
        return R.ok(kitchenRequisitionService.submit(request, includeBoard));
    }

    @PostMapping("/approve")
    public R<KitchenBoard> approve(@RequestBody ApproveRequest request) {
        return R.ok(kitchenRequisitionService.approve(request));
    }

    @PostMapping("/return")
    public R<KitchenBoard> sendBack(@RequestBody ReturnRequest request) {
        return R.ok(kitchenRequisitionService.sendBack(request));
    }

    @PostMapping("/resubmit")
    public R<KitchenBoard> resubmit(@RequestBody ResubmitRequest request) {
        return R.ok(kitchenRequisitionService.resubmit(request));
    }

    @PostMapping("/loss")
    public R<KitchenBoard> loss(@RequestBody LossRequest request) {
        return R.ok(kitchenRequisitionService.loss(request));
    }

    @PostMapping("/precious")
    public R<KitchenBoard> precious(@RequestBody PreciousRequest request) {
        return R.ok(kitchenRequisitionService.precious(request));
    }

    @PostMapping("/collection-config")
    public R<KitchenBoard> collectionConfig(@RequestBody CutoffRequest request) {
        return R.ok(kitchenRequisitionService.updateCutoff(request));
    }
}
