class InvoiceService extends BaseService implements Auditable {
    private final Gateway gateway;

    public InvoiceService(Gateway gateway) {
        this.gateway = gateway;
    }

    public void sendInvoice() {
    }
}

abstract class BaseService {
    protected Logger logger;

    public void validate() {
    }
}

interface Auditable {
    default void audit(String action) {
    }
}
