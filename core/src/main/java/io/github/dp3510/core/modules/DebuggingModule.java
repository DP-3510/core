package io.github.dp3510.core.modules;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.configuration.LxConfigurableInt;

public class DebuggingModule implements LxConfigurableInt {
    
    public final long TOGGLE_TIME_HOURS;
    
    public final boolean CORE_OUT_PUT;
    public final boolean CORE_EVENT_OUT_PUT;
    public final boolean INFO_OUT_PUT;
    public final boolean MESSAGE_OUT_PUT;
    
    public final boolean SECURITY_OUT_PUT;
    public final boolean WARNING_OUT_PUT;
    
    public final boolean ERROR_OUT_PUT;
    public final boolean EXCEPTION_OUT_PUT;

    public final boolean ARE_SET;

    public DebuggingModule() {
        this.TOGGLE_TIME_HOURS = 0;

        this.CORE_OUT_PUT = true;
        this.CORE_EVENT_OUT_PUT = true;
        this.INFO_OUT_PUT = false;
        this.MESSAGE_OUT_PUT = true;

        this.SECURITY_OUT_PUT = true;
        this.WARNING_OUT_PUT = true;
        
        this.ERROR_OUT_PUT = true;
        this.EXCEPTION_OUT_PUT = true;
        
        this.ARE_SET = false;
    }

    // compatibility overload: callers built before the CORE status keep the
    // documented default (CORE output enabled) without naming the new flag
    public DebuggingModule(
        long TOGGLE_TIME_HOURS,
        boolean INFO_OUT_PUT,
        boolean MESSAGE_OUT_PUT,
        boolean SECURITY_OUT_PUT,
        boolean WARNING_OUT_PUT,
        boolean ERROR_OUT_PUT,
        boolean EXCEPTION_OUT_PUT
    ) {
        this(TOGGLE_TIME_HOURS, true, true, INFO_OUT_PUT, MESSAGE_OUT_PUT, SECURITY_OUT_PUT, WARNING_OUT_PUT, ERROR_OUT_PUT, EXCEPTION_OUT_PUT);
    }

    // compatibility overload: callers built before the CORE-event channel
    // keep the documented default (CORE-event console output enabled)
    // without naming the new flag
    public DebuggingModule(
        long TOGGLE_TIME_HOURS,
        boolean CORE_OUT_PUT,
        boolean INFO_OUT_PUT,
        boolean MESSAGE_OUT_PUT,
        boolean SECURITY_OUT_PUT,
        boolean WARNING_OUT_PUT,
        boolean ERROR_OUT_PUT,
        boolean EXCEPTION_OUT_PUT
    ) {
        this(TOGGLE_TIME_HOURS, CORE_OUT_PUT, true, INFO_OUT_PUT, MESSAGE_OUT_PUT, SECURITY_OUT_PUT, WARNING_OUT_PUT, ERROR_OUT_PUT, EXCEPTION_OUT_PUT);
    }

    public DebuggingModule(
        long TOGGLE_TIME_HOURS,
        boolean CORE_OUT_PUT,
        boolean CORE_EVENT_OUT_PUT,
        boolean INFO_OUT_PUT,
        boolean MESSAGE_OUT_PUT,
        boolean SECURITY_OUT_PUT,
        boolean WARNING_OUT_PUT,
        boolean ERROR_OUT_PUT,
        boolean EXCEPTION_OUT_PUT
    ) {
        this.TOGGLE_TIME_HOURS = TOGGLE_TIME_HOURS;

        this.CORE_OUT_PUT = CORE_OUT_PUT;
        this.CORE_EVENT_OUT_PUT = CORE_EVENT_OUT_PUT;
        this.INFO_OUT_PUT = INFO_OUT_PUT;
        this.MESSAGE_OUT_PUT = MESSAGE_OUT_PUT;

        this.SECURITY_OUT_PUT = SECURITY_OUT_PUT;
        this.WARNING_OUT_PUT = WARNING_OUT_PUT;
        
        this.ERROR_OUT_PUT = ERROR_OUT_PUT;
        this.EXCEPTION_OUT_PUT = EXCEPTION_OUT_PUT;
        
        this.ARE_SET = true;
    }
}
