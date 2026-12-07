package kr.teamagent.chunkprofile.service;

import java.math.BigDecimal;
import java.util.List;

import lombok.Getter;
import lombok.Setter;

/**
 * 청킹 프로파일 정책 (TB_CHUNK_PROF)
 *
 * 판정 규칙(ruleKey, ruleDesc)과 청킹 알고리즘(chunkAlgoCd, chunkOptJson)은 RAG 프로파일러 코드와
 * 맞물려 있어 화면에서 바꾸지 않는다. 저장 API는 크기 3개·사용 여부·판정 순서만 반영한다.
 */
@Getter
@Setter
public class ChunkProfileVO {

    private String profId;
    private String profCd;
    private String profNm;
    private String description;

    private String ruleKey;
    private String ruleDesc;

    private String chunkAlgoCd;
    private String chunkAlgoNm;
    private String chunkOptJson;
    private String chunkOptDesc;

    private Integer chunkSize;
    private Integer chunkMinSize;
    private Integer chunkOverlap;

    private Integer recChunkSize;
    private Integer recChunkMinSize;
    private Integer recChunkOverlap;
    private String recBasisDesc;

    private String defaultYn;
    private String useYn;
    private Integer sortOrd;

    private String sizeModifyDt;
    private String reindexReqDt;
    private String reindexReqUserId;
    /** 크기를 바꾼 뒤 아직 재색인을 요청하지 않았으면 Y (SIZE_MODIFY_DT > REINDEX_REQ_DT) */
    private String reindexNeededYn;

    private String modifyDt;
    private String modifyUserId;
    private String modifyUserNm;

    /** 조회 전용 — 이 프로파일에 배정된 문서 수 */
    private Integer docCnt;

    /** 재색인 영향 조회·요청 파라미터 */
    private List<String> profIdList;

    /** 문서별 프로파일 변경 파라미터 (assignDoc.do / resetDocAssign.do / selectDocMetric.do) */
    private String docFileId;
    private String assignRsn;

    /** 상단 통계 카드 */
    @Getter
    @Setter
    public static class SummaryVO {
        private Integer activeProfCnt;
        private Integer assignedDocCnt;
        /** 아직 판정 안 된 문서 (CHUNK_PROF_ID IS NULL) */
        private Integer unassignedDocCnt;
        private Integer manualDocCnt;
        /** 아직 프로파일 방식으로 전환되지 않은 데이터셋 (CHUNK_PROF_USE_YN = 'N') */
        private Integer legacyDsCnt;
        private String lastModifyDt;
        private String lastModifyUserNm;
    }

    /** 재색인 영향 */
    @Getter
    @Setter
    public static class ImpactVO {
        private Integer targetDocCnt;
        private Integer totalDocCnt;
        private Integer manualDocCnt;
        /** 프로파일별 대상 문서 수 */
        private List<ChunkProfileVO> dataList;
        /** 다시 구축해야 하는 데이터셋 (프로파일 방식 'Y'만) */
        private List<ReindexDatasetVO> datasetList;
    }

    /** 재색인 대상 데이터셋 */
    @Getter
    @Setter
    public static class ReindexDatasetVO {
        private String datasetId;
        private String dsNm;
        private Integer targetDocCnt;
    }

    /** 문서 배정 근거 (TB_DOC_STRUCT_METRIC + TB_DOC_FILE 배정 정보) */
    @Getter
    @Setter
    public static class DocMetricVO {
        private String docFileId;
        private String fileName;
        private String fileType;
        private String chunkProfId;
        private String profCd;
        private String profNm;
        private String profAssignTp;
        private String profAssignDt;
        private String profAssignUserNm;
        private String profAssignRsn;

        /** 프로파일러가 판정한 값 (수동 배정이어도 그대로 남는다). 측정 기록이 없으면 null */
        private String autoProfCd;
        private String ruleKey;
        private String profilerVer;
        private Integer pages;
        private Integer scannedPages;
        private BigDecimal tableAreaPct;
        private BigDecimal mathPer1kw;
        private BigDecimal imgAreaPct;
        private BigDecimal shallPer1kw;
        private BigDecimal hangulPct;
        private String measureErr;
        private String measureDt;
    }

    /**
     * 미배정 문서 판정 ('판정 실행' 모달) — 대상 문서 한 행.
     * 조회 시에는 문서 정보만, 판정 후에는 결과(profCd~measureErr)까지 채운다.
     */
    @Getter
    @Setter
    public static class DocJudgeVO {
        private String docFileId;
        private String fileName;
        private String fileType;

        /** 판정 결과 — 판정 전에는 null */
        private String profCd;
        private String profNm;
        /** 배정을 결정한 지표 키. 기본 프로파일로 간 경우 "" */
        private String ruleKey;
        /** 배정을 결정한 지표 값 (예: 표 면적 23.4) */
        private BigDecimal ruleValue;
        /** 지표를 실제로 쟀는지 — PDF 외 형식·측정 실패면 N */
        private String measuredYn;
        private String measureErr;
        /** DB 적재 성공 여부 */
        private String savedYn;
    }

    /** 미배정 문서 판정 실행 결과 */
    @Getter
    @Setter
    public static class DocJudgeRunVO {
        private List<DocJudgeVO> resultList;
        /** 실행 후에도 남은 미배정 문서 수 (한 번에 처리하는 건수를 넘긴 경우) */
        private Integer remainCnt;
    }
}
