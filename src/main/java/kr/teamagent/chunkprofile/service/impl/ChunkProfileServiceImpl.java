package kr.teamagent.chunkprofile.service.impl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.StringUtils;

import org.egovframe.rte.fdl.cmmn.EgovAbstractServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import kr.teamagent.chunkprofile.service.ChunkProfileVO;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import kr.teamagent.chunkprofile.service.ChunkProfileVO.DocJudgeRunVO;
import kr.teamagent.chunkprofile.service.ChunkProfileVO.DocJudgeVO;
import kr.teamagent.chunkprofile.service.ChunkProfileVO.DocMetricVO;
import kr.teamagent.chunkprofile.service.ChunkProfileVO.ImpactVO;
import kr.teamagent.chunkprofile.service.ChunkProfileVO.SummaryVO;
import kr.teamagent.common.apilog.service.impl.ApiCallLogServiceImpl;
import kr.teamagent.common.util.PropertyUtil;
import kr.teamagent.common.util.SessionUtil;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * 청킹 프로파일 정책 (TB_CHUNK_PROF) · 문서별 프로파일 배정 (TB_DOC_FILE.CHUNK_PROF_ID)
 *
 * - 운영자가 바꿀 수 있는 값은 청크 크기 3개·사용 여부·판정 순서뿐이다. 판정 규칙·알고리즘은 RAG 프로파일러 코드와 맞물려 있다.
 * - 기본 프로파일(DEFAULT_YN='Y')은 끄거나 순서를 바꿀 수 없다 (판정에 안 걸린 문서의 fallback).
 * - 권한은 컨트롤러의 @RequirePermission(menu="/chunk-profile")이 검사한다.
 * - 이 프로젝트는 @Transactional이 동작하지 않으므로 여러 건 저장은 transactionTemplate으로 묶는다.
 */
@Service
public class ChunkProfileServiceImpl extends EgovAbstractServiceImpl {

    /**
     * 청크 크기 허용 범위.
     * ⚠ 프론트 청킹 프로파일 편집 모달의 슬라이더 범위와 값이 같아야 한다.
     */
    private static final int CHUNK_SIZE_MIN = 400;
    private static final int CHUNK_SIZE_MAX = 2000;
    private static final int CHUNK_MIN_SIZE_MIN = 50;
    private static final int CHUNK_MIN_SIZE_MAX = 600;
    private static final int CHUNK_OVERLAP_MIN = 0;
    private static final int CHUNK_OVERLAP_MAX = 400;
    private static final int ASSIGN_RSN_MAX = 500;

    /**
     * 미배정 문서 판정 — 한 번에 처리하는 최대 건수와 RAG 응답 대기 시간.
     * 문서당 1~3초(+S3 다운로드)라 30건이면 1~2분. 남으면 화면에서 다시 실행한다.
     * ⚠ 프론트 판정 모달 안내 문구(최대 30건)와 맞춘다.
     */
    private static final int JUDGE_BATCH_MAX = 30;
    private static final int JUDGE_READ_TIMEOUT_SEC = 180;

    @Autowired
    private ChunkProfileDAO chunkProfileDAO;

    @Autowired
    private ApiCallLogServiceImpl apiCallLogService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    /* ===================== 조회 ===================== */

    public SummaryVO selectChunkProfileSummary() throws Exception {
        return chunkProfileDAO.selectChunkProfileSummary();
    }

    public List<ChunkProfileVO> selectChunkProfileList() throws Exception {
        return chunkProfileDAO.selectChunkProfileList();
    }

    /** 기본(fallback) 프로파일. 데이터셋 저장 시 TB_DS 청킹 컬럼에 복사한다 */
    public ChunkProfileVO selectDefaultChunkProfile() throws Exception {
        ChunkProfileVO def = chunkProfileDAO.selectDefaultChunkProfile();
        if (def == null) {
            throw new IllegalStateException("기본 청킹 프로파일(DEFAULT_YN='Y')이 없습니다. TB_CHUNK_PROF를 확인하세요.");
        }
        return def;
    }

    /* ===================== 정책 변경 ===================== */

    /**
     * 프로파일 저장 — 크기 3개와 사용 여부만 반영하고 나머지 필드는 무시한다.
     * @return 저장 후 프로파일
     */
    public ChunkProfileVO saveChunkProfile(ChunkProfileVO param) throws Exception {
        if (param == null || isBlank(param.getProfId())) {
            throw new IllegalArgumentException("profId는 필수입니다.");
        }
        ChunkProfileVO saved = chunkProfileDAO.selectChunkProfile(param.getProfId());
        if (saved == null) {
            throw new IllegalArgumentException("존재하지 않는 프로파일입니다.");
        }
        String userId = SessionUtil.getUserId();

        String useYn = param.getUseYn();
        if (useYn != null && !"Y".equals(useYn) && !"N".equals(useYn)) {
            throw new IllegalArgumentException("사용 여부는 Y 또는 N 이어야 합니다.");
        }
        if ("Y".equals(saved.getDefaultYn()) && "N".equals(useYn)) {
            throw new IllegalArgumentException("기본 프로파일은 끌 수 없습니다.");
        }

        boolean hasSize = param.getChunkSize() != null || param.getChunkMinSize() != null || param.getChunkOverlap() != null;
        ChunkProfileVO sizeVO = null;
        if (hasSize) {
            int chunkSize = orElse(param.getChunkSize(), saved.getChunkSize());
            int chunkMinSize = orElse(param.getChunkMinSize(), saved.getChunkMinSize());
            int chunkOverlap = orElse(param.getChunkOverlap(), saved.getChunkOverlap());

            validateRange("최대 크기", chunkSize, CHUNK_SIZE_MIN, CHUNK_SIZE_MAX);
            validateRange("최소 크기", chunkMinSize, CHUNK_MIN_SIZE_MIN, CHUNK_MIN_SIZE_MAX);
            validateRange("오버랩", chunkOverlap, CHUNK_OVERLAP_MIN, CHUNK_OVERLAP_MAX);
            if (chunkMinSize >= chunkSize) {
                throw new IllegalArgumentException("최소 크기는 최대 크기보다 작아야 합니다.");
            }
            if (chunkOverlap >= chunkSize) {
                throw new IllegalArgumentException("오버랩은 최대 크기보다 작아야 합니다.");
            }

            sizeVO = new ChunkProfileVO();
            sizeVO.setProfId(saved.getProfId());
            sizeVO.setChunkSize(chunkSize);
            sizeVO.setChunkMinSize(chunkMinSize);
            sizeVO.setChunkOverlap(chunkOverlap);
            sizeVO.setModifyUserId(userId);
        }

        final ChunkProfileVO sizeTarget = sizeVO;
        inTransaction(() -> {
            if (useYn != null && !useYn.equals(saved.getUseYn())) {
                ChunkProfileVO useVO = new ChunkProfileVO();
                useVO.setProfId(saved.getProfId());
                useVO.setUseYn(useYn);
                useVO.setModifyUserId(userId);
                chunkProfileDAO.updateUseYn(useVO);
            }
            if (sizeTarget != null) {
                chunkProfileDAO.updateChunkSize(sizeTarget);
            }
        });

        return chunkProfileDAO.selectChunkProfile(saved.getProfId());
    }

    /**
     * 판정 순서 일괄 변경. 기본 프로파일은 항상 마지막이라 대상에서 제외한다.
     * @param orderList [{ profId, sortOrd }, ...]
     */
    public void updateChunkProfileOrder(List<ChunkProfileVO> orderList) throws Exception {
        if (orderList == null || orderList.isEmpty()) {
            throw new IllegalArgumentException("순서 목록이 비어 있습니다.");
        }
        List<ChunkProfileVO> targetList = new ArrayList<>();
        for (ChunkProfileVO item : orderList) {
            if (item == null || isBlank(item.getProfId()) || item.getSortOrd() == null) {
                continue;
            }
            ChunkProfileVO saved = chunkProfileDAO.selectChunkProfile(item.getProfId());
            if (saved == null || "Y".equals(saved.getDefaultYn())) {
                continue;
            }
            if (item.getSortOrd() < 1 || item.getSortOrd() >= 99) {
                throw new IllegalArgumentException("판정 순서는 1 ~ 98 범위여야 합니다.");
            }
            targetList.add(item);
        }
        if (targetList.isEmpty()) {
            throw new IllegalArgumentException("순서를 바꿀 수 있는 프로파일이 없습니다.");
        }
        chunkProfileDAO.updateChunkProfileOrder(targetList, SessionUtil.getUserId());
    }

    /* ===================== 재색인 ===================== */

    /**
     * 재색인 영향 조회.
     * 판정 규칙은 고정이라 문서 재배정은 일어나지 않는다. 크기를 바꾼 프로파일의 문서가 든
     * 프로파일 방식('Y') 데이터셋만 다시 구축하면 된다.
     */
    public ImpactVO selectReindexImpact(List<String> profIdList) throws Exception {
        ImpactVO impact = new ImpactVO();
        Map<String, Object> docCount = chunkProfileDAO.selectDocCount();
        impact.setTotalDocCnt(toInt(docCount == null ? null : docCount.get("totalDocCnt")));
        impact.setManualDocCnt(toInt(docCount == null ? null : docCount.get("manualDocCnt")));

        if (profIdList == null || profIdList.isEmpty()) {
            impact.setTargetDocCnt(0);
            impact.setDataList(new ArrayList<>());
            impact.setDatasetList(new ArrayList<>());
            return impact;
        }

        List<ChunkProfileVO> dataList = chunkProfileDAO.selectReindexTargetList(profIdList);
        int targetDocCnt = 0;
        boolean includeUnassigned = false;
        for (ChunkProfileVO item : dataList) {
            targetDocCnt += toInt(item.getDocCnt());
            if ("Y".equals(item.getDefaultYn())) {
                includeUnassigned = true;
            }
        }
        impact.setTargetDocCnt(targetDocCnt);
        impact.setDataList(dataList);
        impact.setDatasetList(chunkProfileDAO.selectReindexDatasetList(profIdList, includeUnassigned));
        return impact;
    }

    /**
     * 재색인 요청 기록. 실제 재구축은 데이터셋 화면에서 한다.
     * @return 재구축해야 하는 데이터셋 목록이 든 영향 정보
     */
    public ImpactVO requestReindex(List<String> profIdList) throws Exception {
        if (profIdList == null || profIdList.isEmpty()) {
            throw new IllegalArgumentException("재색인할 프로파일이 없습니다.");
        }
        ChunkProfileVO param = new ChunkProfileVO();
        param.setProfIdList(profIdList);
        param.setReindexReqUserId(SessionUtil.getUserId());
        chunkProfileDAO.updateReindexRequest(param);
        return selectReindexImpact(profIdList);
    }

    /* ===================== 문서별 프로파일 ===================== */

    public DocMetricVO selectDocMetric(String docFileId) throws Exception {
        if (isBlank(docFileId)) {
            throw new IllegalArgumentException("docFileId는 필수입니다.");
        }
        return chunkProfileDAO.selectDocMetric(docFileId);
    }

    /**
     * 수동 배정 (재판정에서 보호된다).
     * @return { changed, datasetIdList } — changed 이면 datasetIdList 데이터셋에서 이 문서를 다시 구축해야 한다
     */
    public Map<String, Object> assignDocProfile(ChunkProfileVO param) throws Exception {
        if (param == null || isBlank(param.getDocFileId()) || isBlank(param.getProfId())) {
            throw new IllegalArgumentException("docFileId, profId는 필수입니다.");
        }
        if (isBlank(param.getAssignRsn())) {
            throw new IllegalArgumentException("변경 사유를 입력해주세요.");
        }
        param.setAssignRsn(param.getAssignRsn().trim());
        if (param.getAssignRsn().length() > ASSIGN_RSN_MAX) {
            throw new IllegalArgumentException("변경 사유는 " + ASSIGN_RSN_MAX + "자 이내로 입력해주세요.");
        }
        ChunkProfileVO prof = chunkProfileDAO.selectChunkProfile(param.getProfId());
        if (prof == null) {
            throw new IllegalArgumentException("존재하지 않는 프로파일입니다.");
        }
        if (!"Y".equals(prof.getUseYn())) {
            throw new IllegalArgumentException("사용하지 않는 프로파일로는 배정할 수 없습니다.");
        }
        return applyDocProfileChange(param, true);
    }

    /**
     * 수동 배정을 풀고 프로파일러 판정으로 되돌린다. 측정 기록이 없으면 '아직 판정 안 됨'(NULL)이 된다.
     * @return { changed, datasetIdList }
     */
    public Map<String, Object> resetDocProfile(ChunkProfileVO param) throws Exception {
        if (param == null || isBlank(param.getDocFileId())) {
            throw new IllegalArgumentException("docFileId는 필수입니다.");
        }
        return applyDocProfileChange(param, false);
    }

    private Map<String, Object> applyDocProfileChange(ChunkProfileVO param, boolean manual) throws Exception {
        String docFileId = param.getDocFileId();
        String before = chunkProfileDAO.selectDocProfId(docFileId);
        param.setModifyUserId(SessionUtil.getUserId());

        int updated = manual ? chunkProfileDAO.updateDocProfManual(param) : chunkProfileDAO.updateDocProfAuto(param);
        if (updated == 0) {
            throw new IllegalArgumentException("문서를 찾을 수 없거나 사용 중지된 문서입니다.");
        }
        String after = chunkProfileDAO.selectDocProfId(docFileId);

        // 프로파일이 그대로면(사유만 고쳤거나 되돌려도 같은 값) 다시 구축할 필요가 없다
        boolean changed = after == null ? before != null : !after.equals(before);
        List<String> datasetIdList = changed ? chunkProfileDAO.selectDocProfDatasetIdList(docFileId) : null;

        Map<String, Object> result = new HashMap<>();
        result.put("changed", changed);
        result.put("datasetIdList", datasetIdList == null ? new ArrayList<String>() : datasetIdList);
        return result;
    }

    /**
     * 선택한 문서의 프로파일 분포 (데이터셋 구축 모달 안내용).
     * PROF_ID 가 null 인 행은 아직 판정 안 된 문서 수다.
     */
    public List<ChunkProfileVO> selectDocProfDist(List<String> docFileIdList) throws Exception {
        if (docFileIdList == null || docFileIdList.isEmpty()) {
            return new ArrayList<>();
        }
        return chunkProfileDAO.selectDocProfDist(docFileIdList);
    }

    /* ===================== 미배정 문서 판정 ===================== */

    /** 미배정 문서 목록 ('판정 실행' 모달) — 한 번에 판정하는 건수만큼만 보여준다 */
    public List<DocJudgeVO> selectUnassignedDocList() throws Exception {
        return chunkProfileDAO.selectUnassignedDocList(JUDGE_BATCH_MAX);
    }

    /**
     * 미배정 문서 판정 실행 — RAG /pre_processing/profile_docs 동기 호출.
     *
     * 대상은 화면이 보낸 목록이 아니라 실행 시점에 서버에서 다시 고른다
     * (그 사이 업로드 판정이 끝났거나 수동 배정된 문서를 건드리지 않게).
     * 문서당 1~3초라 건수를 JUDGE_BATCH_MAX 로 제한하고 읽기 타임아웃을 늘린다.
     *
     * @throws IllegalStateException AI 서버 주소 미설정·호출 실패
     */
    public DocJudgeRunVO runDocProfile() throws Exception {
        DocJudgeRunVO run = new DocJudgeRunVO();
        List<DocJudgeVO> targets = chunkProfileDAO.selectUnassignedDocList(JUDGE_BATCH_MAX);
        if (targets.isEmpty()) {
            run.setResultList(targets);
            run.setRemainCnt(0);
            return run;
        }

        String apiUrl = PropertyUtil.getProperty("Globals.chunkProfile.profileDocs.apiUrl");
        if (StringUtils.isBlank(apiUrl)) {
            throw new IllegalStateException("판정 서버 주소가 설정되지 않았습니다. (Globals.chunkProfile.profileDocs.apiUrl)");
        }

        List<String> docFileIdList = new ArrayList<>();
        for (DocJudgeVO t : targets) {
            docFileIdList.add(t.getDocFileId());
        }
        JsonArray results = callProfileDocs(apiUrl, docFileIdList);

        // 프로파일 코드 → 이름 (화면 표시용)
        Map<String, String> profNmByCd = new HashMap<>();
        for (ChunkProfileVO p : chunkProfileDAO.selectChunkProfileList()) {
            profNmByCd.put(p.getProfCd(), p.getProfNm());
        }
        Map<String, JsonObject> resultById = new HashMap<>();
        for (JsonElement el : results) {
            JsonObject o = el.getAsJsonObject();
            resultById.put(jsonStr(o, "doc_file_id"), o);
        }

        // 대상 순서대로 결과를 붙인다. 결과가 없는 문서(로컬 파일 없음 등)는 판정 전 상태로 남는다.
        for (DocJudgeVO t : targets) {
            JsonObject o = resultById.get(t.getDocFileId());
            if (o == null) {
                continue;
            }
            String profCd = jsonStr(o, "profile_cd");
            t.setProfCd(profCd);
            t.setProfNm(profNmByCd.get(profCd));
            t.setRuleKey(jsonStr(o, "rule_key"));
            if (o.has("rule_value") && !o.get("rule_value").isJsonNull()) {
                t.setRuleValue(o.get("rule_value").getAsBigDecimal());
            }
            t.setMeasuredYn(o.has("measured") && !o.get("measured").isJsonNull() && o.get("measured").getAsBoolean() ? "Y" : "N");
            t.setMeasureErr(jsonStr(o, "error"));
            t.setSavedYn(o.has("saved") && !o.get("saved").isJsonNull() && o.get("saved").getAsBoolean() ? "Y" : "N");
        }

        run.setResultList(targets);
        run.setRemainCnt(chunkProfileDAO.selectChunkProfileSummary().getUnassignedDocCnt());
        return run;
    }

    /** RAG 판정 호출 → results 배열. 실패하면 IllegalStateException */
    private JsonArray callProfileDocs(String apiUrl, List<String> docFileIdList) {
        OkHttpClient client = new OkHttpClient.Builder()
                .readTimeout(JUDGE_READ_TIMEOUT_SEC, TimeUnit.SECONDS)
                .build();
        Map<String, Object> payload = new HashMap<>();
        payload.put("doc_file_id", docFileIdList);
        String jsonBody = new Gson().toJson(payload);

        long startMs = System.currentTimeMillis();
        String errorMsg = null;
        try {
            Request request = new Request.Builder()
                    .url(apiUrl)
                    .post(RequestBody.create(jsonBody, MediaType.get("application/json; charset=utf-8")))
                    .build();
            try (Response response = client.newCall(request).execute()) {
                if (!response.isSuccessful() || response.body() == null) {
                    errorMsg = "HTTP " + response.code();
                    throw new IllegalStateException("판정 서버 호출에 실패했습니다. (" + errorMsg + ")");
                }
                JsonObject json = new Gson().fromJson(response.body().string(), JsonObject.class);
                if (!"done".equalsIgnoreCase(jsonStr(json, "status"))) {
                    errorMsg = "status=" + jsonStr(json, "status") + ", error_content=" + jsonStr(json, "error_content");
                    throw new IllegalStateException("판정 서버 처리에 실패했습니다. (" + jsonStr(json, "error_content") + ")");
                }
                return json.has("results") && json.get("results").isJsonArray()
                        ? json.getAsJsonArray("results") : new JsonArray();
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            errorMsg = e.getMessage();
            throw new IllegalStateException("판정 서버 연동 중 오류가 발생했습니다.", e);
        } finally {
            int respMs = (int) Math.min(System.currentTimeMillis() - startMs, Integer.MAX_VALUE);
            apiCallLogService.insertSilently(null, null, apiUrl, "-", "chunk_profile_judge", jsonBody, 0, 0, respMs,
                    errorMsg == null ? "Y" : "N", errorMsg, SessionUtil.getUserId());
        }
    }

    private String jsonStr(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }

    /* ===================== 내부 ===================== */

    @FunctionalInterface
    private interface TxWork {
        void run() throws Exception;
    }

    /** DB 작업 묶음 — 예외가 나면 롤백 (checked 예외는 RuntimeException으로 감싸 그대로 전달) */
    private void inTransaction(TxWork work) {
        transactionTemplate.execute((status) -> {
            try {
                work.run();
                return null;
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException(e.getMessage(), e);
            }
        });
    }

    private void validateRange(String label, int value, int min, int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(label + "는 " + min + " ~ " + max + " 범위로 입력해주세요.");
        }
    }

    private int orElse(Integer value, Integer fallback) {
        if (value != null) {
            return value;
        }
        return fallback == null ? 0 : fallback;
    }

    private int toInt(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value == null) {
            return 0;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
