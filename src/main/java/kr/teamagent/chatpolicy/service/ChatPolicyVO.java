package kr.teamagent.chatpolicy.service;

import java.util.List;

import lombok.Getter;
import lombok.Setter;

public class ChatPolicyVO {

    /** TB_BAN_WORD */
    @Getter
    @Setter
    public static class BanWordVO {
        private String wordId;
        private String word;
        private String wordType;
        private String useYn;
        private String createDt;
    }

    /** TB_CONTENT_FLTR + TB_CODE (CF000001) */
    @Getter
    @Setter
    public static class PolicyVO {
        private String filterCd;
        private String filterName;
        private String filterDesc;
        private String applyYn;
        private Integer sortOrd;
        private String useYn;
        private String createDt;
        private String modifyDt;
    }

    /** 금지어/필터링 저장 요청용 */
    @Getter
    @Setter
    public static class FilterSaveVO {
        private List<BanWordVO> inputBanWords;
        private List<BanWordVO> outputBanWords;
        private List<PolicyVO> policies;
    }

    /** TB_TOKEN_LMT */
    @Getter
    @Setter
    public static class TokenLmtVO {
        private String limitId;
        private Integer maxInTokens;
        private Integer maxOutTokens;
        private Integer ctxtWin;
        private Integer dayUserLmt;
        private Integer monOrgLmt;
        private Integer rateLmtRpm;
        private Integer minRespLen;
        private Integer respTmo;
        private Integer retryCnt;
        private String streamYn;
        private String modifyDt;
    }

}
