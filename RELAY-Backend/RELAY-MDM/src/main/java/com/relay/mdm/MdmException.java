package com.relay.mdm;

public class MdmException extends RuntimeException {
    final int status;
    final String code;
    public MdmException(int status,String code,String message) {
        super(message); this.status=status; this.code=code;
    }
    static MdmException bad(String message){return new MdmException(400,"MDM.VALIDATION",message);}
    static MdmException forbidden(){return new MdmException(403,"AUTH.ACCESS.DENIED","没有该操作权限");}
    static MdmException missing(){return new MdmException(404,"MDM.NOT_FOUND","资料不存在");}
    static MdmException conflict(String message){return new MdmException(409,"MDM.CONFLICT",message);}
}
