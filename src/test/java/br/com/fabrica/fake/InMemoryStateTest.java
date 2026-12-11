package br.com.fabrica.fake;

import br.com.fabrica.application.port.StatePort;
import br.com.fabrica.contract.StatePortContract;

class InMemoryStateTest extends StatePortContract {

    private final StatePort state = new InMemoryState();

    @Override
    protected StatePort state() {
        return state;
    }
}
