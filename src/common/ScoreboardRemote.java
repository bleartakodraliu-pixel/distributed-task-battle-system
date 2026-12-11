package common;

import java.rmi.Remote;
import java.rmi.RemoteException;


public interface ScoreboardRemote extends Remote {


    String getScoreboard() throws RemoteException;

    int getPoints(String player) throws RemoteException;


    void reset() throws RemoteException;
}
